package com.dakprep.embedding;

import com.dakprep.ingest.PdfIngestionService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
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
 * Manual bilingual (EN + HI) retrieval evaluation harness.
 * Excluded from routine `mvn test` via Maven Surefire `<excludedGroups>manual-eval</excludedGroups>`.
 *
 * Run explicitly:
 *   mvn test -Dgroups=manual-eval -Dsurefire.excludedGroups= -Dtest=BilingualRetrievalEvalTest
 *
 * Optional overrides (env vars or -D system properties):
 *   EMBEDDING_MODEL (default: gemini-embedding-001)
 *   EMBEDDING_MODEL_VERSION (default: v1)
 *   EMBEDDING_DIMENSIONS (default: 768)
 *   EMBEDDING_BATCH_SIZE (default: 25)
 */
@Tag("manual-eval")
class BilingualRetrievalEvalTest {

    private static final int TOP_K = 5;
    private static final DateTimeFormatter FILE_TS =
            DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmmss").withZone(ZoneOffset.UTC);

    record QueryCase(
            String id,
            String ruleId,
            String language,
            String query,
            List<Integer> expectedPages,
            List<Integer> expectedChunkIndexes
    ) {
    }

    @Test
    void evaluateBilingualRetrieval() throws IOException {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        Map<String, String> env = loadDotEnv();

        String dbUrl = config("DB_URL", env, "jdbc:postgresql://localhost:5432/postprep");
        String dbUser = config("DB_USER", env, "postprep");
        String dbPass = config("DB_PASS", env, "");
        String geminiApiKey = config("GEMINI_API_KEY", env, "");

        String modelName = config("EMBEDDING_MODEL", env, "gemini-embedding-001");
        if (modelName.startsWith("TBD")) {
            modelName = "gemini-embedding-001";
        }
        String modelVersion = config("EMBEDDING_MODEL_VERSION", env, "v1");
        if (modelVersion.startsWith("TBD")) {
            modelVersion = "v1";
        }
        int dimensions = Integer.parseInt(config("EMBEDDING_DIMENSIONS", env, "768"));
        int batchSize = Integer.parseInt(config("EMBEDDING_BATCH_SIZE", env, "25"));

        assertThat(geminiApiKey)
                .withFailMessage("GEMINI_API_KEY must be set in .env or environment to run manual-eval")
                .isNotBlank();
        assertThat(dbPass)
                .withFailMessage("DB_PASS must be set in .env or environment to run manual-eval")
                .isNotBlank();

        DriverManagerDataSource dataSource = new DriverManagerDataSource(dbUrl, dbUser, dbPass);
        dataSource.setDriverClassName("org.postgresql.Driver");
        JdbcTemplate jdbcTemplate = new JdbcTemplate(dataSource);

        Long sourceId = jdbcTemplate.queryForObject(
                "SELECT id FROM sources WHERE file_name = ?",
                Long.class,
                PdfIngestionService.ACTIVE_SOURCE_FILE
        );
        assertThat(sourceId)
                .withFailMessage("Expected ingested source '%s' in sources table", PdfIngestionService.ACTIVE_SOURCE_FILE)
                .isNotNull();

        GeminiChunkEmbeddingClient embeddingClient =
                new GeminiChunkEmbeddingClient(geminiApiKey, modelName, modelVersion, dimensions);
        VectorSearchService searchService = new VectorSearchService(jdbcTemplate);

        VectorSearchService.EmbedSummary embedSummary =
                searchService.embedPendingChunks(sourceId, embeddingClient, batchSize);

        System.out.printf(Locale.ROOT,
                "%n=== Embedding Summary (%s, version=%s, dims=%d) ===%n"
                        + "Active chunks: %d | Skipped (already embedded): %d | Newly embedded: %d | Elapsed: %.2fs%n%n",
                modelName, modelVersion, dimensions,
                embedSummary.totalActiveChunks(),
                embedSummary.skippedAlreadyEmbedded(),
                embedSummary.newlyEmbedded(),
                embedSummary.elapsedMs() / 1000.0
        );

        ObjectMapper mapper = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);
        List<QueryCase> queries;
        try (InputStream in = getClass().getResourceAsStream("/eval/bilingual_retrieval_queries.json")) {
            assertThat(in).withFailMessage("Missing eval/bilingual_retrieval_queries.json").isNotNull();
            queries = mapper.readValue(in, new TypeReference<>() {
            });
        }

        int enTotal = 0, enTop1Page = 0, enTop5Page = 0, enTop1Chunk = 0, enTop5Chunk = 0;
        int hiTotal = 0, hiTop1Page = 0, hiTop5Page = 0, hiTop1Chunk = 0, hiTop5Chunk = 0;

        List<Map<String, Object>> queryResults = new ArrayList<>();
        List<String> missedDetails = new ArrayList<>();

        for (QueryCase qc : queries) {
            long qStart = System.currentTimeMillis();
            float[] queryVec = embeddingClient.embedQuery(qc.query());
            List<VectorSearchService.ChunkSearchHit> hits = searchService.searchTopK(
                    sourceId, queryVec, modelName, modelVersion, dimensions, TOP_K
            );
            long qElapsedMs = System.currentTimeMillis() - qStart;

            Integer rankPage = null;
            Integer rankChunk = null;
            List<Map<String, Object>> serializedHits = new ArrayList<>();
            for (int i = 0; i < hits.size(); i++) {
                VectorSearchService.ChunkSearchHit h = hits.get(i);
                if (rankPage == null && qc.expectedPages().contains(h.pageNumber())) {
                    rankPage = i + 1;
                }
                if (rankChunk == null && qc.expectedChunkIndexes().contains(h.chunkIndex())) {
                    rankChunk = i + 1;
                }
                Map<String, Object> hm = new LinkedHashMap<>();
                hm.put("rank", i + 1);
                hm.put("chunkId", h.chunkId());
                hm.put("chunkIndex", h.chunkIndex());
                hm.put("pageNumber", h.pageNumber());
                hm.put("clauseRef", h.clauseRef());
                hm.put("cosineDistance", round4(h.cosineDistance()));
                hm.put("cosineSimilarity", round4(h.cosineSimilarity()));
                hm.put("snippet", snippet(h.content(), 200));
                serializedHits.add(hm);
            }

            boolean hitTop1Page = rankPage != null && rankPage == 1;
            boolean hitTop5Page = rankPage != null && rankPage <= 5;
            boolean hitTop1Chunk = rankChunk != null && rankChunk == 1;
            boolean hitTop5Chunk = rankChunk != null && rankChunk <= 5;

            if ("en".equalsIgnoreCase(qc.language())) {
                enTotal++;
                if (hitTop1Page) enTop1Page++;
                if (hitTop5Page) enTop5Page++;
                if (hitTop1Chunk) enTop1Chunk++;
                if (hitTop5Chunk) enTop5Chunk++;
            } else {
                hiTotal++;
                if (hitTop1Page) hiTop1Page++;
                if (hitTop5Page) hiTop5Page++;
                if (hitTop1Chunk) hiTop1Chunk++;
                if (hitTop5Chunk) hiTop5Chunk++;
            }

            System.out.printf(Locale.ROOT,
                    "[%s] %-19s | expectedPages=%-10s expectedChunks=%-10s | pageRank=%-4s chunkRank=%-4s | top1=(p%d,c%d,sim=%.4f) | %dms%n",
                    qc.id(),
                    qc.ruleId(),
                    qc.expectedPages(),
                    qc.expectedChunkIndexes(),
                    rankPage == null ? "MISS" : rankPage,
                    rankChunk == null ? "MISS" : rankChunk,
                    hits.isEmpty() ? -1 : hits.getFirst().pageNumber(),
                    hits.isEmpty() ? -1 : hits.getFirst().chunkIndex(),
                    hits.isEmpty() ? 0.0 : hits.getFirst().cosineSimilarity(),
                    qElapsedMs
            );

            if (!hitTop5Page || !hitTop5Chunk) {
                StringBuilder sb = new StringBuilder();
                sb.append(String.format(Locale.ROOT,
                        "MISSED %s (%s) expectedPages=%s expectedChunks=%s query=\"%s\"%n",
                        qc.id(), qc.ruleId(), qc.expectedPages(), qc.expectedChunkIndexes(), qc.query()));
                for (int i = 0; i < Math.min(3, hits.size()); i++) {
                    VectorSearchService.ChunkSearchHit h = hits.get(i);
                    sb.append(String.format(Locale.ROOT,
                            "   #%d page=%d chunk=%d sim=%.4f clause=%s | %s%n",
                            i + 1, h.pageNumber(), h.chunkIndex(), h.cosineSimilarity(), h.clauseRef(), snippet(h.content(), 180)));
                }
                missedDetails.add(sb.toString());
            }

            Map<String, Object> qm = new LinkedHashMap<>();
            qm.put("id", qc.id());
            qm.put("ruleId", qc.ruleId());
            qm.put("language", qc.language());
            qm.put("query", qc.query());
            qm.put("expectedPages", qc.expectedPages());
            qm.put("expectedChunkIndexes", qc.expectedChunkIndexes());
            qm.put("pageHitRank", rankPage);
            qm.put("chunkHitRank", rankChunk);
            qm.put("hitTop1Page", hitTop1Page);
            qm.put("hitTop5Page", hitTop5Page);
            qm.put("hitTop1Chunk", hitTop1Chunk);
            qm.put("hitTop5Chunk", hitTop5Chunk);
            qm.put("latencyMs", qElapsedMs);
            qm.put("topHits", serializedHits);
            queryResults.add(qm);
        }

        if (!missedDetails.isEmpty()) {
            System.out.println("\n=== Missed Queries (Top-3 Retrieved) ===");
            missedDetails.forEach(System.out::print);
        }

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("en", buildLangMetrics(enTotal, enTop1Page, enTop5Page, enTop1Chunk, enTop5Chunk));
        summary.put("hi", buildLangMetrics(hiTotal, hiTop1Page, hiTop5Page, hiTop1Chunk, hiTop5Chunk));
        summary.put("overall", buildLangMetrics(
                enTotal + hiTotal,
                enTop1Page + hiTop1Page,
                enTop5Page + hiTop5Page,
                enTop1Chunk + hiTop1Chunk,
                enTop5Chunk + hiTop5Chunk
        ));

        System.out.printf(Locale.ROOT,
                "%n=== Bilingual Retrieval Hit Rates (%s, dims=%d) ===%n"
                        + "EN (n=%d): Page Top-1=%d/%d (%.1f%%) Top-5=%d/%d (%.1f%%) | Chunk Top-1=%d/%d (%.1f%%) Top-5=%d/%d (%.1f%%)%n"
                        + "HI (n=%d): Page Top-1=%d/%d (%.1f%%) Top-5=%d/%d (%.1f%%) | Chunk Top-1=%d/%d (%.1f%%) Top-5=%d/%d (%.1f%%)%n",
                modelName, dimensions,
                enTotal, enTop1Page, enTotal, pct(enTop1Page, enTotal), enTop5Page, enTotal, pct(enTop5Page, enTotal),
                enTop1Chunk, enTotal, pct(enTop1Chunk, enTotal), enTop5Chunk, enTotal, pct(enTop5Chunk, enTotal),
                hiTotal, hiTop1Page, hiTotal, pct(hiTop1Page, hiTotal), hiTop5Page, hiTotal, pct(hiTop5Page, hiTotal),
                hiTop1Chunk, hiTotal, pct(hiTop1Chunk, hiTotal), hiTop5Chunk, hiTotal, pct(hiTop5Chunk, hiTotal)
        );

        Map<String, Object> report = new LinkedHashMap<>();
        report.put("timestampUtc", Instant.now().toString());
        report.put("sourceFile", PdfIngestionService.ACTIVE_SOURCE_FILE);
        report.put("sourceId", sourceId);
        report.put("embeddingModel", modelName);
        report.put("embeddingModelVersion", modelVersion);
        report.put("outputDimensionality", dimensions);
        report.put("documentTaskType", "RETRIEVAL_DOCUMENT");
        report.put("queryTaskType", "RETRIEVAL_QUERY");
        report.put("distanceMetric", "pgvector_cosine_distance (<=>)");
        report.put("l2Normalized", true);
        report.put("topK", TOP_K);
        report.put("embeddingSummary", Map.of(
                "totalActiveChunks", embedSummary.totalActiveChunks(),
                "skippedAlreadyEmbedded", embedSummary.skippedAlreadyEmbedded(),
                "newlyEmbedded", embedSummary.newlyEmbedded(),
                "elapsedMs", embedSummary.elapsedMs()
        ));
        report.put("metrics", summary);
        report.put("results", queryResults);

        Path evalDir = Files.exists(Path.of("..")) ? Path.of("../eval-results") : Path.of("eval-results");
        Files.createDirectories(evalDir);
        String safeModel = modelName.replaceAll("[^a-zA-Z0-9._-]", "_");
        Path reportPath = evalDir.resolve(FILE_TS.format(Instant.now()) + "_" + safeModel + "_" + dimensions + "d_retrieval.json");
        Files.writeString(reportPath, mapper.writeValueAsString(report), StandardCharsets.UTF_8);

        System.out.println("\nJSON report written to: " + reportPath.toAbsolutePath().normalize());
    }

    private static Map<String, Object> buildLangMetrics(
            int total, int top1Page, int top5Page, int top1Chunk, int top5Chunk
    ) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("totalQueries", total);
        m.put("pageTop1Hits", top1Page);
        m.put("pageTop1Pct", round1(pct(top1Page, total)));
        m.put("pageTop5Hits", top5Page);
        m.put("pageTop5Pct", round1(pct(top5Page, total)));
        m.put("chunkTop1Hits", top1Chunk);
        m.put("chunkTop1Pct", round1(pct(top1Chunk, total)));
        m.put("chunkTop5Hits", top5Chunk);
        m.put("chunkTop5Pct", round1(pct(top5Chunk, total)));
        return m;
    }

    private static double pct(int hits, int total) {
        return total == 0 ? 0.0 : (hits * 100.0) / total;
    }

    private static double round1(double v) {
        return Math.round(v * 10.0) / 10.0;
    }

    private static double round4(double v) {
        return Math.round(v * 10000.0) / 10000.0;
    }

    private static String snippet(String text, int maxLen) {
        if (text == null) {
            return "";
        }
        String collapsed = text.replaceAll("\\s+", " ").trim();
        return collapsed.length() <= maxLen ? collapsed : collapsed.substring(0, maxLen) + "...";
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
