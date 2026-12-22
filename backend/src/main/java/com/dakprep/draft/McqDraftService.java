package com.dakprep.draft;

import com.dakprep.ai.AiProviderProperties;
import com.dakprep.embedding.ChunkEmbeddingClient;
import com.dakprep.embedding.EmbeddingProperties;
import com.dakprep.embedding.GeminiChunkEmbeddingClient;
import com.dakprep.embedding.VectorSearchService;
import com.dakprep.fact.VerifiedFact;
import com.dakprep.fact.VerifiedFactRepository;
import com.dakprep.ingest.PdfIngestionService;
import com.dakprep.question.OptionApprovalStatus;
import com.dakprep.question.Question;
import com.dakprep.question.QuestionOption;
import com.dakprep.question.QuestionRepository;
import com.dakprep.source.SourceDocument;
import com.dakprep.source.SourceDocumentRepository;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import org.springframework.ai.ollama.api.OllamaChatOptions;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;
import java.util.NoSuchElementException;

@Service
public class McqDraftService {

    private final SourceDocumentRepository sourceDocumentRepository;
    private final VerifiedFactRepository verifiedFactRepository;
    private final QuestionRepository questionRepository;
    private final VectorSearchService vectorSearchService;
    private final McqDraftValidator draftValidator;
    private final AiProviderProperties aiProviderProperties;
    private final EmbeddingProperties embeddingProperties;
    private final ObjectProvider<ChatModel> chatModelProvider;
    private final String geminiApiKey;

    public McqDraftService(
            SourceDocumentRepository sourceDocumentRepository,
            VerifiedFactRepository verifiedFactRepository,
            QuestionRepository questionRepository,
            VectorSearchService vectorSearchService,
            McqDraftValidator draftValidator,
            AiProviderProperties aiProviderProperties,
            EmbeddingProperties embeddingProperties,
            ObjectProvider<ChatModel> chatModelProvider,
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
        this.geminiApiKey = geminiApiKey;
    }

    @Transactional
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

        SourceDocument source = sourceDocumentRepository.findAll().stream()
                .filter(s -> s.getFileName().equalsIgnoreCase(PdfIngestionService.ACTIVE_SOURCE_FILE))
                .findFirst()
                .orElseThrow(() -> new NoSuchElementException("Active source not ingested: " + PdfIngestionService.ACTIVE_SOURCE_FILE));

        VerifiedFact linkedRule = null;
        if (request.ruleId() != null) {
            linkedRule = verifiedFactRepository.findById(request.ruleId())
                    .orElseThrow(() -> new NoSuchElementException("Rule not found: " + request.ruleId()));
        }

        ChunkEmbeddingClient embeddingClient = new GeminiChunkEmbeddingClient(
                geminiApiKey,
                modelName,
                embeddingProperties.modelVersion(),
                embeddingProperties.dimensions()
        );
        float[] queryVec = embeddingClient.embedQuery(request.topic());
        List<VectorSearchService.ChunkSearchHit> chunks = vectorSearchService.searchTopK(
                source.getId(),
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
                source.getDocumentTitle(),
                source.getOfficialUrl(),
                chunks
        );

        ChatOptions options = buildChatOptions(aiProviderProperties.provider());
        Prompt prompt = new Prompt(List.of(new SystemMessage(systemPrompt), new UserMessage(userPrompt)), options);
        String rawOutput = chatModel.call(prompt).getResult().getOutput().getText();

        GeneratedMcqPayload payload = draftValidator.parseAndValidate(
                rawOutput,
                chunks,
                source.getDocumentTitle(),
                source.getOfficialUrl()
        );

        Question question = new Question(
                linkedRule,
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

        List<GeneratedMcqPayload.GeneratedOption> sortedOptions = payload.options().stream()
                .sorted(Comparator.comparing(GeneratedMcqPayload.GeneratedOption::label))
                .toList();

        for (GeneratedMcqPayload.GeneratedOption opt : sortedOptions) {
            question.addOption(new QuestionOption(
                    opt.label(),
                    opt.text().trim(),
                    opt.isCorrect(),
                    opt.explanation().trim(),
                    OptionApprovalStatus.PENDING
            ));
        }

        Question saved = questionRepository.save(question);
        List<Long> chunkIds = chunks.stream().map(VectorSearchService.ChunkSearchHit::chunkId).toList();
        List<DraftMcqResponse.DraftOptionDto> optionDtos = sortedOptions.stream()
                .map(o -> new DraftMcqResponse.DraftOptionDto(o.label(), o.text().trim(), o.isCorrect(), o.explanation().trim()))
                .toList();

        return new DraftMcqResponse(
                saved.getId(),
                linkedRule == null ? null : linkedRule.getId(),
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

    static ChatOptions buildChatOptions(String provider) {
        if ("gemini".equalsIgnoreCase(provider)) {
            return GoogleGenAiChatOptions.builder()
                    .temperature(McqDraftPromptBuilder.DEFAULT_TEMPERATURE)
                    .maxOutputTokens(McqDraftPromptBuilder.DEFAULT_MAX_OUTPUT_TOKENS)
                    .responseMimeType(McqDraftPromptBuilder.JSON_MIME_TYPE)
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
