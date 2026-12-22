package com.dakprep.draft;

import com.dakprep.ai.AiProviderProperties;
import com.dakprep.embedding.ChunkEmbeddingClient;
import com.dakprep.embedding.EmbeddingProperties;
import com.dakprep.embedding.GeminiChunkEmbeddingClient;
import com.dakprep.embedding.VectorSearchService;
import com.dakprep.fact.VerifiedFact;
import com.dakprep.fact.VerifiedFactRepository;
import com.dakprep.ingest.PdfIngestionService;
import com.dakprep.question.LanguageCode;
import com.dakprep.question.OptionApprovalStatus;
import com.dakprep.question.OptionLabel;
import com.dakprep.question.Question;
import com.dakprep.question.QuestionOption;
import com.dakprep.question.QuestionRepository;
import com.dakprep.source.SourceDocument;
import com.dakprep.source.SourceDocumentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import org.springframework.ai.google.genai.common.GoogleGenAiThinkingLevel;
import org.springframework.ai.ollama.api.OllamaChatOptions;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Random;
import java.util.concurrent.atomic.AtomicReference;

@Service
public class McqDraftService {

    private static final Logger log = LoggerFactory.getLogger(McqDraftService.class);
    static final int MAX_JSON_RETRIES = 1;

    private final SourceDocumentRepository sourceDocumentRepository;
    private final VerifiedFactRepository verifiedFactRepository;
    private final QuestionRepository questionRepository;
    private final VectorSearchService vectorSearchService;
    private final McqDraftValidator draftValidator;
    private final AiProviderProperties aiProviderProperties;
    private final EmbeddingProperties embeddingProperties;
    private final ObjectProvider<ChatModel> chatModelProvider;
    private final ChunkEmbeddingClient injectedEmbeddingClient;
    private final TransactionOperations transactionOperations;
    private final String geminiApiKey;
    private final AtomicReference<ChunkEmbeddingClient> cachedGeminiClient = new AtomicReference<>();
    private Random shuffleRandom = new SecureRandom();

    @Autowired
    public McqDraftService(
            SourceDocumentRepository sourceDocumentRepository,
            VerifiedFactRepository verifiedFactRepository,
            QuestionRepository questionRepository,
            VectorSearchService vectorSearchService,
            McqDraftValidator draftValidator,
            AiProviderProperties aiProviderProperties,
            EmbeddingProperties embeddingProperties,
            ObjectProvider<ChatModel> chatModelProvider,
            ObjectProvider<ChunkEmbeddingClient> embeddingClientProvider,
            ObjectProvider<TransactionOperations> transactionOperationsProvider,
            @Value("${GEMINI_API_KEY:}") String geminiApiKey
    ) {
        this.sourceDocumentRepository = sourceDocumentRepository;
        this.verifiedFactRepository = verifiedFactRepository;
        this.questionRepository = questionRepository;
        this.vectorSearchService = vectorSearchService;
        this.draftValidator = draftValidator;
        this.aiProviderProperties = aiProviderProperties;
        this.embeddingProperties = embeddingProperties;
        this.chatModelProvider = chatModelProvider;
        this.injectedEmbeddingClient = embeddingClientProvider == null ? null : embeddingClientProvider.getIfAvailable();
        this.transactionOperations = transactionOperationsProvider == null ? null : transactionOperationsProvider.getIfAvailable();
        this.geminiApiKey = geminiApiKey;
    }

    /**
     * Generates and persists a DRAFT MCQ.
     * Deliberately NOT annotated with {@code @Transactional} so external HTTP calls
     * (embedding query + LLM chat call) never hold a PostgreSQL connection open.
     */
    public DraftMcqResponse generateDraft(DraftMcqRequest request) {
        ChatModel chatModel = chatModelProvider.getIfAvailable();
        if (chatModel == null) {
            throw new IllegalStateException("No ChatModel bean is active for provider '" + aiProviderProperties.provider() + "'");
        }
        String modelName = embeddingProperties.model();
        if (modelName == null || modelName.isBlank() || modelName.startsWith("TBD")) {
            throw new IllegalStateException(
                    "EMBEDDING_MODEL is not configured yet (set EMBEDDING_MODEL to the approved model before drafting)"
            );
        }

        // Short read-only DB lookup (no transaction held during external network calls)
        DraftContext context = loadDraftContext(request.ruleId(), request.resolvedSourceFileName(PdfIngestionService.ACTIVE_SOURCE_FILE));
        ChunkEmbeddingClient embeddingClient = resolveEmbeddingClient(modelName);

        // External HTTP call #1: embed user query
        float[] queryVec = embeddingClient.embedQuery(request.topic());

        // Fast pgvector retrieval query
        List<VectorSearchService.ChunkSearchHit> chunks = vectorSearchService.searchTopK(
                context.source().getId(),
                queryVec,
                embeddingClient.modelName(),
                embeddingClient.modelVersion(),
                embeddingClient.dimensions(),
                request.resolvedTopK()
        );
        if (chunks.isEmpty()) {
            throw new IllegalStateException("No embedded chunks available for retrieval");
        }

        String systemPrompt = McqDraftPromptBuilder.buildSystemPrompt();
        String userPrompt = McqDraftPromptBuilder.buildUserPrompt(
                request.topic(),
                request.language(),
                request.difficultyLevel(),
                request.readingLevel(),
                context.source().getDocumentTitle(),
                context.source().getOfficialUrl(),
                chunks
        );

        // External HTTP call #2: LLM chat generation (at most 1 retry strictly on JSON deserialization failure)
        ChatOptions options = buildChatOptions(aiProviderProperties.provider());
        GeneratedMcqPayload payload = callAndValidateWithJsonRetry(
                chatModel,
                systemPrompt,
                userPrompt,
                options,
                chunks,
                context.source().getDocumentTitle(),
                context.source().getOfficialUrl(),
                request.language()
        );

        // Shuffle options server-side so AI drafts do not cluster on a single letter (e.g. B),
        // preserving each option's text, isCorrect flag, and explanation together under its new label.
        List<GeneratedMcqPayload.GeneratedOption> shuffledOptions = shuffleOptions(payload.options(), shuffleRandom);

        // Short write transaction for persisting the validated DRAFT question and its 4 options
        Question saved = executeInTransaction(() -> {
            Question question = new Question(
                    context.linkedRule(),
                    request.tracks(),
                    request.circle(),
                    request.language(),
                    request.difficultyLevel(),
                    request.readingLevel(),
                    payload.stem().trim(),
                    payload.citationDoc().trim(),
                    payload.citationClause().trim(),
                    payload.citationPage(),
                    payload.citationUrl().trim()
            );
            for (GeneratedMcqPayload.GeneratedOption opt : shuffledOptions) {
                question.addOption(new QuestionOption(
                        opt.label(),
                        opt.text().trim(),
                        opt.isCorrect(),
                        opt.explanation().trim(),
                        OptionApprovalStatus.PENDING
                ));
            }
            return questionRepository.save(question);
        });

        List<Long> chunkIds = chunks.stream().map(VectorSearchService.ChunkSearchHit::chunkId).toList();
        List<DraftMcqResponse.DraftOptionDto> optionDtos = shuffledOptions.stream()
                .map(o -> new DraftMcqResponse.DraftOptionDto(o.label(), o.text().trim(), o.isCorrect(), o.explanation().trim()))
                .toList();

        return new DraftMcqResponse(
                saved.getId(),
                context.linkedRule() == null ? null : context.linkedRule().getId(),
                saved.getStatus(),
                saved.getTracks(),
                saved.getCircle(),
                saved.getLanguage().getCode(),
                saved.getDifficultyLevel(),
                saved.getReadingLevel(),
                saved.getStem(),
                optionDtos,
                saved.getCitationDoc(),
                saved.getCitationClause(),
                saved.getCitationPage(),
                saved.getCitationUrl(),
                chunkIds,
                aiProviderProperties.provider(),
                McqDraftPromptBuilder.PROMPT_VERSION
        );
    }

    private DraftContext loadDraftContext(Long ruleId, String sourceFileName) {
        SourceDocument source = sourceDocumentRepository.findAll().stream()
                .filter(s -> s.getFileName().equalsIgnoreCase(sourceFileName))
                .findFirst()
                .orElseThrow(() -> new NoSuchElementException("Source not ingested: " + sourceFileName));

        VerifiedFact linkedRule = null;
        if (ruleId != null) {
            linkedRule = verifiedFactRepository.findById(ruleId)
                    .orElseThrow(() -> new NoSuchElementException("Rule not found: " + ruleId));
        }
        return new DraftContext(source, linkedRule);
    }

    private ChunkEmbeddingClient resolveEmbeddingClient(String modelName) {
        if (injectedEmbeddingClient != null) {
            return injectedEmbeddingClient;
        }
        String normalizedModel = modelName.trim();
        String rawVersion = embeddingProperties.modelVersion();
        String normalizedVersion = (rawVersion == null || rawVersion.isBlank()) ? "v1" : rawVersion.trim();
        ChunkEmbeddingClient existing = cachedGeminiClient.get();
        if (existing != null
                && existing.modelName().equals(normalizedModel)
                && existing.modelVersion().equals(normalizedVersion)
                && existing.dimensions() == embeddingProperties.dimensions()) {
            return existing;
        }
        ChunkEmbeddingClient created = new GeminiChunkEmbeddingClient(
                geminiApiKey,
                normalizedModel,
                normalizedVersion,
                embeddingProperties.dimensions()
        );
        cachedGeminiClient.compareAndSet(existing, created);
        return cachedGeminiClient.get();
    }

    private <T> T executeInTransaction(java.util.function.Supplier<T> work) {
        if (transactionOperations == null) {
            return work.get();
        }
        return transactionOperations.execute(status -> work.get());
    }

    private record DraftContext(SourceDocument source, VerifiedFact linkedRule) {
    }

    static List<GeneratedMcqPayload.GeneratedOption> shuffleOptions(
            List<GeneratedMcqPayload.GeneratedOption> options,
            Random random
    ) {
        List<GeneratedMcqPayload.GeneratedOption> mutable = new ArrayList<>(options);
        Collections.shuffle(mutable, random);
        OptionLabel[] labels = OptionLabel.values();
        List<GeneratedMcqPayload.GeneratedOption> relabeled = new ArrayList<>(mutable.size());
        for (int i = 0; i < mutable.size(); i++) {
            GeneratedMcqPayload.GeneratedOption opt = mutable.get(i);
            relabeled.add(new GeneratedMcqPayload.GeneratedOption(
                    labels[i],
                    opt.text(),
                    opt.isCorrect(),
                    opt.explanation()
            ));
        }
        return relabeled;
    }

    private GeneratedMcqPayload callAndValidateWithJsonRetry(
            ChatModel chatModel,
            String systemPrompt,
            String userPrompt,
            ChatOptions options,
            List<VectorSearchService.ChunkSearchHit> chunks,
            String documentTitle,
            String officialUrl,
            LanguageCode language
    ) {
        for (int attempt = 0; attempt <= MAX_JSON_RETRIES; attempt++) {
            List<org.springframework.ai.chat.messages.Message> messages = attempt == 0
                    ? List.of(new SystemMessage(systemPrompt), new UserMessage(userPrompt))
                    : List.of(
                            new SystemMessage(systemPrompt),
                            new UserMessage(userPrompt),
                            new UserMessage(McqDraftPromptBuilder.buildJsonRetryCorrectionPrompt())
                    );
            ChatResponse response = chatModel.call(new Prompt(messages, options));
            String rawOutput = response.getResult().getOutput().getText();
            String finishReason = response.getResult().getMetadata() == null
                    ? "UNKNOWN"
                    : String.valueOf(response.getResult().getMetadata().getFinishReason());
            int rawLength = rawOutput == null ? 0 : rawOutput.length();
            try {
                return draftValidator.parseAndValidate(rawOutput, chunks, documentTitle, officialUrl, language);
            } catch (MalformedMcqJsonException ex) {
                if (attempt < MAX_JSON_RETRIES) {
                    log.warn("MCQ JSON deserialization failed on attempt {} (finishReason={}, rawLength={}, reason={}); retrying once.",
                            attempt + 1, finishReason, rawLength, ex.getMessage());
                } else {
                    log.error("MCQ JSON deserialization failed after {} retry (finishReason={}, rawLength={}, reason={}).",
                            MAX_JSON_RETRIES, finishReason, rawLength, ex.getMessage());
                    throw ex;
                }
            }
        }
        throw new IllegalStateException("Unreachable JSON retry loop exit");
    }

    static ChatOptions buildChatOptions(String provider) {
        if ("gemini".equalsIgnoreCase(provider)) {
            return GoogleGenAiChatOptions.builder()
                    .maxOutputTokens(McqDraftPromptBuilder.DEFAULT_MAX_OUTPUT_TOKENS)
                    .responseMimeType(McqDraftPromptBuilder.JSON_MIME_TYPE)
                    .responseSchema(McqDraftPromptBuilder.GEMINI_MCQ_RESPONSE_SCHEMA)
                    .thinkingLevel(GoogleGenAiThinkingLevel.LOW)
                    .build();
        }
        if ("ollama".equalsIgnoreCase(provider)) {
            return OllamaChatOptions.builder()
                    .temperature(McqDraftPromptBuilder.DEFAULT_TEMPERATURE)
                    .numPredict(McqDraftPromptBuilder.DEFAULT_MAX_OUTPUT_TOKENS)
                    .format(McqDraftPromptBuilder.OLLAMA_JSON_FORMAT)
                    .build();
        }
        return ChatOptions.builder()
                .temperature(McqDraftPromptBuilder.DEFAULT_TEMPERATURE)
                .maxTokens(McqDraftPromptBuilder.DEFAULT_MAX_OUTPUT_TOKENS)
                .build();
    }
}
