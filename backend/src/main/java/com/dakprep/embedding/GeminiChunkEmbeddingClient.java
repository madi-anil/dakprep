package com.dakprep.embedding;

import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.ai.google.genai.GoogleGenAiEmbeddingConnectionDetails;
import org.springframework.ai.google.genai.text.GoogleGenAiTextEmbeddingModel;
import org.springframework.ai.google.genai.text.GoogleGenAiTextEmbeddingOptions;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/**
 * Gemini embedding client built on Spring AI's Google GenAI Text Embedding model.
 * Uses RETRIEVAL_DOCUMENT for chunk ingestion and RETRIEVAL_QUERY for search queries,
 * with configurable model name, outputDimensionality (dimensions), and exponential backoff on HTTP 429.
 */
public class GeminiChunkEmbeddingClient implements ChunkEmbeddingClient {

    private static final int MAX_ATTEMPTS = 5;
    private static final long INITIAL_BACKOFF_MS = 1500L;

    private final GoogleGenAiTextEmbeddingModel embeddingModel;
    private final String modelName;
    private final String modelVersion;
    private final int dimensions;

    public GeminiChunkEmbeddingClient(String apiKey, String modelName, String modelVersion, int dimensions) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalArgumentException("GEMINI_API_KEY must not be blank");
        }
        if (modelName == null || modelName.isBlank()) {
            throw new IllegalArgumentException("EMBEDDING_MODEL must not be blank");
        }
        if (dimensions <= 0) {
            throw new IllegalArgumentException("EMBEDDING_DIMENSIONS must be positive");
        }

        this.modelName = modelName.trim();
        this.modelVersion = (modelVersion == null || modelVersion.isBlank()) ? "v1" : modelVersion.trim();
        this.dimensions = dimensions;

        GoogleGenAiEmbeddingConnectionDetails connectionDetails = GoogleGenAiEmbeddingConnectionDetails.builder()
                .apiKey(apiKey.trim())
                .build();

        GoogleGenAiTextEmbeddingOptions defaultOptions = GoogleGenAiTextEmbeddingOptions.builder()
                .model(this.modelName)
                .taskType(GoogleGenAiTextEmbeddingOptions.TaskType.RETRIEVAL_DOCUMENT)
                .dimensions(this.dimensions)
                .build();

        this.embeddingModel = new GoogleGenAiTextEmbeddingModel(connectionDetails, defaultOptions);
    }

    @Override
    public List<float[]> embedDocuments(List<String> texts) {
        if (texts == null || texts.isEmpty()) {
            return List.of();
        }
        GoogleGenAiTextEmbeddingOptions docOptions = GoogleGenAiTextEmbeddingOptions.builder()
                .model(modelName)
                .taskType(GoogleGenAiTextEmbeddingOptions.TaskType.RETRIEVAL_DOCUMENT)
                .dimensions(dimensions)
                .build();

        EmbeddingResponse response = executeWithBackoff(
                () -> embeddingModel.call(new EmbeddingRequest(texts, docOptions))
        );
        List<float[]> vectors = response.getResults().stream()
                .sorted(Comparator.comparingInt(Embedding::getIndex))
                .map(Embedding::getOutput)
                .map(GeminiChunkEmbeddingClient::l2Normalize)
                .toList();

        if (vectors.size() != texts.size()) {
            throw new IllegalStateException(
                    "Expected " + texts.size() + " embeddings from " + modelName + " but received " + vectors.size()
            );
        }
        for (float[] vec : vectors) {
            if (vec.length != dimensions) {
                throw new IllegalStateException(
                        "Expected embedding dimension " + dimensions + " but received " + vec.length
                );
            }
        }
        return vectors;
    }

    @Override
    public float[] embedQuery(String query) {
        if (query == null || query.isBlank()) {
            throw new IllegalArgumentException("query must not be blank");
        }
        GoogleGenAiTextEmbeddingOptions queryOptions = GoogleGenAiTextEmbeddingOptions.builder()
                .model(modelName)
                .taskType(GoogleGenAiTextEmbeddingOptions.TaskType.RETRIEVAL_QUERY)
                .dimensions(dimensions)
                .build();

        EmbeddingResponse response = executeWithBackoff(
                () -> embeddingModel.call(new EmbeddingRequest(List.of(query), queryOptions))
        );
        if (response.getResults().isEmpty()) {
            throw new IllegalStateException("Empty embedding response for query");
        }
        float[] vec = l2Normalize(response.getResults().getFirst().getOutput());
        if (vec.length != dimensions) {
            throw new IllegalStateException(
                    "Expected query embedding dimension " + dimensions + " but received " + vec.length
            );
        }
        return vec;
    }

    @Override
    public String modelName() {
        return modelName;
    }

    @Override
    public String modelVersion() {
        return modelVersion;
    }

    @Override
    public int dimensions() {
        return dimensions;
    }

    static <T> T executeWithBackoff(Supplier<T> action) {
        long backoffMs = INITIAL_BACKOFF_MS;
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            try {
                return action.get();
            } catch (RuntimeException ex) {
                if (attempt == MAX_ATTEMPTS || !isRetryableRateLimit(ex)) {
                    throw ex;
                }
                sleepQuietly(backoffMs);
                backoffMs = Math.min(backoffMs * 2, 30_000L);
            }
        }
        throw new IllegalStateException("Unreachable retry loop exit");
    }

    static boolean isRetryableRateLimit(Throwable ex) {
        Throwable cursor = ex;
        while (cursor != null) {
            String msg = cursor.getMessage();
            if (msg != null) {
                String lower = msg.toLowerCase(Locale.ROOT);
                if (lower.contains("429")
                        || lower.contains("resource_exhausted")
                        || lower.contains("rate limit")
                        || lower.contains("quota")
                        || lower.contains("503")
                        || lower.contains("unavailable")) {
                    return true;
                }
            }
            cursor = cursor.getCause();
        }
        return false;
    }

    private static void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted during embedding retry backoff", ie);
        }
    }

    static float[] l2Normalize(float[] input) {
        double sumSquares = 0.0;
        for (float v : input) {
            if (!Float.isFinite(v)) {
                throw new IllegalStateException("Embedding vector contains non-finite value: " + v);
            }
            sumSquares += (double) v * (double) v;
        }
        double norm = Math.sqrt(sumSquares);
        if (norm == 0.0) {
            return input.clone();
        }
        float[] normalized = new float[input.length];
        for (int i = 0; i < input.length; i++) {
            normalized[i] = (float) (input[i] / norm);
        }
        return normalized;
    }
}
