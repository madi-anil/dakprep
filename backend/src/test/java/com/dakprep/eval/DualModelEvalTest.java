package com.dakprep.eval;

import com.dakprep.draft.GeneratedMcqPayload;
import com.dakprep.draft.MalformedMcqJsonException;
import com.dakprep.draft.McqDraftPromptBuilder;
import com.dakprep.draft.McqDraftValidator;
import com.dakprep.embedding.GeminiChunkEmbeddingClient;
import com.dakprep.embedding.VectorSearchService;
import com.dakprep.ingest.PdfIngestionService;
import com.dakprep.question.LanguageCode;
import com.dakprep.question.ReadingLevel;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.google.genai.Client;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.google.genai.GoogleGenAiChatModel;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import org.springframework.ai.google.genai.common.GoogleGenAiThinkingLevel;
import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.ai.ollama.api.OllamaApi;
import org.springframework.ai.ollama.api.OllamaChatOptions;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Step 7 dual-model manual evaluation harness (excluded from routine `mvn test`).
 * Runs identical prompts, identical retrieved chunks, and identical generation settings
 * across Gemini (`gemini-3.5-flash-lite`) and Ollama (`gemma3:4b`).
 *
 * Dry-run fixture: 5 questions only (NOT a 50-question human-verified golden set).
 *
 * Run explicitly:
 *   mvn test -Dgroups=manual-eval "-Dsurefire.excludedGroups=" -Dtest=DualModelEvalTest
 */
@Tag("manual-eval")
class DualModelEvalTest {

    private static final int TOP_K = 5;
    private static final int MAX_OUTPUT_TOKENS = McqDraftPromptBuilder.DEFAULT_MAX_OUTPUT_TOKENS;
    private static final double TEMPERATURE = McqDraftPromptBuilder.DEFAULT_TEMPERATURE;
    private static final DateTimeFormatter FILE_TS =
            DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmmss").withZone(ZoneOffset.UTC);

    record DryRunItem(
            String id,
            String ruleCode,
            String topic,
            String language,
            int difficultyLevel,
            String readingLevel,
            List<Integer> expectedPages,
            List<String> requiredFactKeywords
    ) {
    }

    record PreparedPrompt(
            DryRunItem item,
            List<VectorSearchService.ChunkSearchHit> chunks,
            List<Long> chunkIds,
            String systemPrompt,
            String userPrompt
    ) {
    }

    @Test
    void runFiveQuestionDualModelDryRun() throws Exception {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        Map<String, String> env = loadDotEnv();

        String dbUrl = config("DB_URL", env, "jdbc:postgresql://localhost:5432/postprep");
        String dbUser = config("DB_USER", env, "postprep");
        String dbPass = config("DB_PASS", env, "");
        String geminiApiKey = config("GEMINI_API_KEY", env, "");
        String geminiModel = config("GEMINI_CHAT_MODEL", env, "gemini-3.5-flash-lite");
        String ollamaBaseUrl = config("OLLAMA_BASE_URL", env, "http://localhost:11434");
        String ollamaModel = config("OLLAMA_CHAT_MODEL", env, "gemma3:4b");

        String embeddingModel = config("EMBEDDING_MODEL", env, "gemini-embedding-001");
        if (embeddingModel.startsWith("TBD")) {
            embeddingModel = "gemini-embedding-001";
        }
        String embeddingVersion = config("EMBEDDING_MODEL_VERSION", env, "v1");
        if (embeddingVersion.startsWith("TBD")) {
            embeddingVersion = "v1";
        }
        int embeddingDims = Integer.parseInt(config("EMBEDDING_DIMENSIONS", env, "768"));

        assertThat(geminiApiKey).withFailMessage("GEMINI_API_KEY is required").isNotBlank();
        assertThat(dbPass).withFailMessage("DB_PASS is required").isNotBlank();

        DriverManagerDataSource ds = new DriverManagerDataSource(dbUrl, dbUser, dbPass);
        ds.setDriverClassName("org.postgresql.Driver");
        JdbcTemplate jdbc = new JdbcTemplate(ds);

        Map<String, Object> sourceRow = jdbc.queryForMap(
                "SELECT id, document_title, official_url FROM sources WHERE file_name = ?",
                PdfIngestionService.ACTIVE_SOURCE_FILE
        );
        Long sourceId = ((Number) sourceRow.get("id")).longValue();
        String docTitle = String.valueOf(sourceRow.get("document_title"));
        String officialUrl = String.valueOf(sourceRow.get("official_url"));

        ObjectMapper mapper = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);
        List<DryRunItem> items;
        try (InputStream in = getClass().getResourceAsStream("/eval/dry_run_5_questions.json")) {
            assertThat(in).withFailMessage("Missing eval/dry_run_5_questions.json").isNotNull();
            items = mapper.readValue(in, new TypeReference<>() {
            });
        }

        // Retrieve chunks ONCE so both providers receive byte-identical context & prompts
        GeminiChunkEmbeddingClient embedClient =
                new GeminiChunkEmbeddingClient(geminiApiKey, embeddingModel, embeddingVersion, embeddingDims);
        VectorSearchService searchService = new VectorSearchService(jdbc);
        String systemPrompt = McqDraftPromptBuilder.buildSystemPrompt();

        List<PreparedPrompt> prepared = new ArrayList<>();
        for (DryRunItem item : items) {
            float[] qVec = embedClient.embedQuery(item.topic());
            List<VectorSearchService.ChunkSearchHit> chunks = searchService.searchTopK(
                    sourceId, qVec, embeddingModel, embeddingVersion, embeddingDims, TOP_K
            );
            assertThat(chunks).withFailMessage("No chunks retrieved for %s", item.id()).isNotEmpty();
            List<Long> chunkIds = chunks.stream().map(VectorSearchService.ChunkSearchHit::chunkId).toList();
            String userPrompt = McqDraftPromptBuilder.buildUserPrompt(
                    item.topic(),
                    LanguageCode.fromCode(item.language()),
                    item.difficultyLevel(),
                    ReadingLevel.valueOf(item.readingLevel()),
                    docTitle,
                    officialUrl,
                    chunks
            );
            prepared.add(new PreparedPrompt(item, chunks, chunkIds, systemPrompt, userPrompt));
        }

        McqDraftValidator validator = new McqDraftValidator(mapper);
        Map<String, Object> providersReport = new LinkedHashMap<>();

        // --- Provider 1: Gemini (native structured JSON schema + LOW thinkingLevel; no unsupported temperature/topK assumptions) ---
        try (Client genAiClient = Client.builder().apiKey(geminiApiKey).build()) {
            ChatModel geminiChat = GoogleGenAiChatModel.builder()
                    .genAiClient(genAiClient)
                    .defaultOptions(GoogleGenAiChatOptions.builder()
                            .model(geminiModel)
                            .maxOutputTokens(MAX_OUTPUT_TOKENS)
                            .responseMimeType(McqDraftPromptBuilder.JSON_MIME_TYPE)
                            .responseSchema(McqDraftPromptBuilder.GEMINI_MCQ_RESPONSE_SCHEMA)
                            .thinkingLevel(GoogleGenAiThinkingLevel.LOW)
                            .build())
                    .build();
            providersReport.put("gemini", evaluateProvider(
                    "gemini", geminiModel, geminiChat, prepared, validator, docTitle, officialUrl
            ));
        }

        // --- Provider 2: Ollama (gracefully skipped if unreachable or model not pulled) ---
        String ollamaStatus = checkOllamaStatus(ollamaBaseUrl, ollamaModel, mapper);
        if ("READY".equals(ollamaStatus)) {
            OllamaApi ollamaApi = OllamaApi.builder().baseUrl(ollamaBaseUrl).build();
            ChatModel ollamaChat = OllamaChatModel.builder()
                    .ollamaApi(ollamaApi)
                    .defaultOptions(OllamaChatOptions.builder()
                            .model(ollamaModel)
                            .temperature(TEMPERATURE)
                            .numPredict(MAX_OUTPUT_TOKENS)
                            .format(McqDraftPromptBuilder.OLLAMA_JSON_FORMAT)
                            .build())
                    .build();
            providersReport.put("ollama", evaluateProvider(
                    "ollama", ollamaModel, ollamaChat, prepared, validator, docTitle, officialUrl
            ));
        } else {
            Map<String, Object> skipped = new LinkedHashMap<>();
            skipped.put("provider", "ollama");
            skipped.put("model", ollamaModel);
            skipped.put("baseUrl", ollamaBaseUrl);
            skipped.put("status", ollamaStatus);
            skipped.put("note", "Ollama leg skipped cleanly because local server or model was unavailable.");
            providersReport.put("ollama", skipped);
        }

        Map<String, Object> report = new LinkedHashMap<>();
        report.put("timestampUtc", Instant.now().toString());
        report.put("dryRunOnly", true);
        report.put("questionCount", items.size());
        report.put("goldenSetNote", "5-question automated dry run only. NOT a 50-question human-verified golden set.");
        report.put("promptVersion", McqDraftPromptBuilder.PROMPT_VERSION);
        report.put("embeddingModel", embeddingModel);
        report.put("embeddingDimensions", embeddingDims);
        report.put("sharedSettings", Map.of(
                "maxOutputTokens", MAX_OUTPUT_TOKENS,
                "jsonMode", true,
                "responseSchema", true,
                "thinkingLevel", "LOW",
                "jsonRetries", 1,
                "topK", TOP_K
        ));
        report.put("sourceDocument", docTitle);
        report.put("providers", providersReport);

        Path evalDir = Files.exists(Path.of("..")) ? Path.of("../eval-results") : Path.of("eval-results");
        Files.createDirectories(evalDir);
        Path reportPath = evalDir.resolve(FILE_TS.format(Instant.now()) + "_dual_model_5q_dry_run.json");
        Files.writeString(reportPath, mapper.writeValueAsString(report), StandardCharsets.UTF_8);

        System.out.println("\n=== Step 7 Dual-Model 5-Question Dry Run Report ===");
        System.out.println("JSON report written to: " + reportPath.toAbsolutePath().normalize());
        System.out.println("Ollama status: " + ollamaStatus);
    }

    private static Map<String, Object> evaluateProvider(
            String providerName,
            String modelName,
            ChatModel chatModel,
            List<PreparedPrompt> preparedPrompts,
            McqDraftValidator validator,
            String docTitle,
            String officialUrl
    ) {
        int total = preparedPrompts.size();
        int rejectedCount = 0;
        int exactPageAndFactHits = 0;
        long totalLatencyMs = 0L;
        long totalPromptTokens = 0L;
        long totalCompletionTokens = 0L;
        boolean usageReported = false;

        List<Map<String, Object>> itemResults = new ArrayList<>();
        for (PreparedPrompt pp : preparedPrompts) {
            DryRunItem item = pp.item();
            long start = System.currentTimeMillis();
            String rawOutput = null;
            String validationError = null;
            GeneratedMcqPayload parsed = null;
            boolean pageMatch = false;
            boolean factKeywordMatch = false;
            Integer promptTokens = null;
            Integer completionTokens = null;
            String finishReason = null;
            Integer rawOutputLength = null;
            int jsonRetryCount = 0;

            try {
                for (int attempt = 0; attempt <= 1; attempt++) {
                    Prompt prompt = attempt == 0
                            ? new Prompt(List.of(
                                    new SystemMessage(pp.systemPrompt()),
                                    new UserMessage(pp.userPrompt())))
                            : new Prompt(List.of(
                                    new SystemMessage(pp.systemPrompt()),
                                    new UserMessage(pp.userPrompt()),
                                    new UserMessage(McqDraftPromptBuilder.buildJsonRetryCorrectionPrompt())));
                    ChatResponse response = callWithBackoff(chatModel, prompt);
                    rawOutput = response.getResult().getOutput().getText();
                    rawOutputLength = rawOutput == null ? 0 : rawOutput.length();
                    if (response.getResult().getMetadata() != null) {
                        finishReason = response.getResult().getMetadata().getFinishReason();
                    }
                    Usage usage = response.getMetadata() == null ? null : response.getMetadata().getUsage();
                    if (usage != null) {
                        int pTok = usage.getPromptTokens() == null ? 0 : usage.getPromptTokens();
                        int cTok = usage.getCompletionTokens() == null ? 0 : usage.getCompletionTokens();
                        promptTokens = (promptTokens == null ? 0 : promptTokens) + pTok;
                        completionTokens = (completionTokens == null ? 0 : completionTokens) + cTok;
                        usageReported = true;
                        totalPromptTokens += pTok;
                        totalCompletionTokens += cTok;
                    }
                    try {
                        parsed = validator.parseAndValidate(rawOutput, pp.chunks(), docTitle, officialUrl);
                        break;
                    } catch (MalformedMcqJsonException jsonEx) {
                        if (attempt == 0) {
                            jsonRetryCount = 1;
                            System.out.printf(Locale.ROOT,
                                    "[%s/%s] JSON deserialization failed on attempt 1 (finish=%s, rawLen=%d, reason=%s); retrying once.%n",
                                    providerName, item.id(), finishReason, rawOutputLength, jsonEx.getMessage());
                        } else {
                            System.out.printf(Locale.ROOT,
                                    "[%s/%s] JSON deserialization failed after 1 retry (finish=%s, rawLen=%d, reason=%s).%n",
                                    providerName, item.id(), finishReason, rawOutputLength, jsonEx.getMessage());
                            throw jsonEx;
                        }
                    }
                }
                pageMatch = item.expectedPages().contains(parsed.citationPage());
                factKeywordMatch = containsFactKeyword(parsed, item.requiredFactKeywords());
                if (pageMatch && factKeywordMatch) {
                    exactPageAndFactHits++;
                }
            } catch (Exception ex) {
                rejectedCount++;
                validationError = ex.getMessage();
            }

            long elapsedMs = System.currentTimeMillis() - start;
            totalLatencyMs += elapsedMs;

            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", item.id());
            row.put("ruleCode", item.ruleCode());
            row.put("retrievedChunkIds", pp.chunkIds());
            row.put("validDraft", parsed != null);
            row.put("citedChunkId", parsed == null ? null : parsed.citationChunkId());
            row.put("citedPage", parsed == null ? null : parsed.citationPage());
            row.put("citedClause", parsed == null ? null : parsed.citationClause());
            row.put("expectedPages", item.expectedPages());
            row.put("pageMatch", pageMatch);
            row.put("factKeywordMatch", factKeywordMatch);
            row.put("exactClauseAccuracyPass", parsed != null && pageMatch && factKeywordMatch);
            row.put("validationError", validationError);
            row.put("finishReason", finishReason);
            row.put("jsonRetryCount", jsonRetryCount);
            row.put("rawOutputLength", validationError == null ? null : rawOutputLength);
            row.put("latencyMs", elapsedMs);
            row.put("promptTokens", promptTokens);
            row.put("completionTokens", completionTokens);
            itemResults.add(row);

            System.out.printf(Locale.ROOT,
                    "[%s/%s] valid=%-5s chunkId=%-4s citedPage=%-4s pageMatch=%-5s factMatch=%-5s finish=%-10s tokens=(%s/%s) latency=%dms%s%n",
                    providerName, item.id(),
                    parsed != null,
                    parsed == null ? "-" : parsed.citationChunkId(),
                    parsed == null ? "-" : parsed.citationPage(),
                    pageMatch, factKeywordMatch,
                    finishReason == null ? "-" : finishReason,
                    promptTokens == null ? "-" : promptTokens,
                    completionTokens == null ? "-" : completionTokens,
                    elapsedMs,
                    validationError == null ? "" : " rawLen=" + rawOutputLength + " error=" + validationError
            );
        }

        double rejectionRatePct = round1(total == 0 ? 0.0 : (rejectedCount * 100.0) / total);
        double exactAccuracyPct = round1(total == 0 ? 0.0 : (exactPageAndFactHits * 100.0) / total);

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("provider", providerName);
        summary.put("model", modelName);
        summary.put("status", "COMPLETED");
        summary.put("totalItems", total);
        summary.put("draftRejectedCount", rejectedCount);
        summary.put("draftRejectionRatePct", rejectionRatePct);
        summary.put("draftRejectionTarget", "< 20%");
        summary.put("exactPageAndFactHits", exactPageAndFactHits);
        summary.put("exactClauseAccuracyPct", exactAccuracyPct);
        summary.put("goldenAccuracyTarget", ">= 95% on 50-question human-verified golden set");
        summary.put("totalLatencyMs", totalLatencyMs);
        summary.put("avgLatencyMs", total == 0 ? 0L : totalLatencyMs / total);
        summary.put("usageReported", usageReported);
        summary.put("totalPromptTokens", usageReported ? totalPromptTokens : null);
        summary.put("totalCompletionTokens", usageReported ? totalCompletionTokens : null);
        summary.put("totalTokens", usageReported ? totalPromptTokens + totalCompletionTokens : null);
        summary.put("pricingNote", "ollama".equals(providerName)
                ? "Local Ollama inference ($0 API cost)."
                : "Verify current Google AI Studio pricing for token-to-cost conversion.");
        summary.put("items", itemResults);
        return summary;
    }

    private static ChatResponse callWithBackoff(ChatModel chatModel, Prompt prompt) {
        long backoffMs = 2000L;
        for (int attempt = 1; attempt <= 4; attempt++) {
            try {
                return chatModel.call(prompt);
            } catch (RuntimeException ex) {
                String msg = String.valueOf(ex.getMessage()).toLowerCase(Locale.ROOT);
                boolean retryable = msg.contains("429") || msg.contains("resource_exhausted") || msg.contains("503");
                if (attempt == 4 || !retryable) {
                    throw ex;
                }
                try {
                    Thread.sleep(backoffMs);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Interrupted during retry backoff", ie);
                }
                backoffMs = Math.min(backoffMs * 2, 20_000L);
            }
        }
        throw new IllegalStateException("Unreachable retry loop exit");
    }

    private static boolean containsFactKeyword(GeneratedMcqPayload parsed, List<String> keywords) {
        if (keywords == null || keywords.isEmpty()) {
            return true;
        }
        StringBuilder corpus = new StringBuilder(parsed.stem().toLowerCase(Locale.ROOT));
        parsed.options().forEach(o -> {
            if (o.isCorrect()) {
                corpus.append(' ').append(o.text().toLowerCase(Locale.ROOT));
                corpus.append(' ').append(o.explanation().toLowerCase(Locale.ROOT));
            }
        });
        String text = corpus.toString();
        return keywords.stream().anyMatch(kw -> text.contains(kw.toLowerCase(Locale.ROOT)));
    }

    private static String checkOllamaStatus(String baseUrl, String targetModel, ObjectMapper mapper) {
        try {
            HttpClient http = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(3))
                    .build();
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(baseUrl.replaceAll("/+$", "") + "/api/tags"))
                    .timeout(Duration.ofSeconds(4))
                    .GET()
                    .build();
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() != 200) {
                return "SKIPPED_HTTP_" + resp.statusCode();
            }
            JsonNode root = mapper.readTree(resp.body());
            JsonNode models = root.path("models");
            for (JsonNode m : models) {
                String name = m.path("name").asText("");
                if (name.equalsIgnoreCase(targetModel) || name.startsWith(targetModel + ":")) {
                    return "READY";
                }
            }
            return "SKIPPED_MODEL_NOT_PULLED";
        } catch (Exception ex) {
            return "SKIPPED_UNREACHABLE";
        }
    }

    private static double round1(double v) {
        return Math.round(v * 10.0) / 10.0;
    }

    private static String config(String key, Map<String, String> dotEnv, String fallback) {
        String sysProp = System.getProperty(key);
        if (sysProp != null && !sysProp.isBlank()) {
            return sysProp.trim();
        }
        String envVal = System.getenv(key);
        if (envVal != null && !envVal.isBlank()) {
            return envVal.trim();
        }
        String fileVal = dotEnv.get(key);
        if (fileVal != null && !fileVal.isBlank()) {
            return fileVal.trim();
        }
        return fallback;
    }

    private static Map<String, String> loadDotEnv() throws IOException {
        Map<String, String> values = new HashMap<>();
        Path path = Files.exists(Path.of("../.env")) ? Path.of("../.env") : Path.of(".env");
        if (!Files.exists(path)) {
            return values;
        }
        for (String line : Files.readAllLines(path, StandardCharsets.UTF_8)) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                continue;
            }
            int eq = trimmed.indexOf('=');
            if (eq > 0) {
                values.put(trimmed.substring(0, eq).trim(), trimmed.substring(eq + 1).trim());
            }
        }
        return values;
    }
}
