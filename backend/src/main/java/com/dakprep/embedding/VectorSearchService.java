package com.dakprep.embedding;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;

/**
 * Manages embeddings and cosine-distance (<=>) similarity search against the untyped
 * pgvector column `chunks.embedding`. No fixed dimension or vector index is assumed here.
 */
@Service
public class VectorSearchService {

    private final JdbcTemplate jdbcTemplate;

    public VectorSearchService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public record ChunkRow(Long id, int chunkIndex, int pageNumber, String clauseRef, String content) {
    }

    public record EmbedSummary(
            int totalActiveChunks,
            int skippedAlreadyEmbedded,
            int newlyEmbedded,
            long elapsedMs
    ) {
    }

    public record ChunkSearchHit(
            Long chunkId,
            int chunkIndex,
            int pageNumber,
            String clauseRef,
            double cosineDistance,
            double cosineSimilarity,
            String content
    ) {
    }

    public EmbedSummary embedPendingChunks(Long sourceId, ChunkEmbeddingClient client, int batchSize) {
        if (sourceId == null) {
            throw new IllegalArgumentException("sourceId must not be null");
        }
        if (batchSize <= 0) {
            throw new IllegalArgumentException("batchSize must be positive");
        }

        long startMs = System.currentTimeMillis();
        Integer totalActiveObj = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM chunks WHERE source_id = ? AND superseded = FALSE",
                Integer.class,
                sourceId
        );
        int totalActive = totalActiveObj == null ? 0 : totalActiveObj;

        List<ChunkRow> pending = jdbcTemplate.query(
                """
                SELECT id, chunk_index, page_number, clause_ref, content
                FROM chunks
                WHERE source_id = ?
                  AND superseded = FALSE
                  AND (
                        embedding IS NULL
                        OR embedding_model IS DISTINCT FROM ?
                        OR embedding_model_version IS DISTINCT FROM ?
                        OR vector_dims(embedding) IS DISTINCT FROM ?
                  )
                ORDER BY chunk_index ASC
                """,
                (rs, rowNum) -> new ChunkRow(
                        rs.getLong("id"),
                        rs.getInt("chunk_index"),
                        rs.getInt("page_number"),
                        rs.getString("clause_ref"),
                        rs.getString("content")
                ),
                sourceId,
                client.modelName(),
                client.modelVersion(),
                client.dimensions()
        );

        int skipped = Math.max(0, totalActive - pending.size());
        int embeddedCount = 0;

        for (int i = 0; i < pending.size(); i += batchSize) {
            List<ChunkRow> batch = pending.subList(i, Math.min(i + batchSize, pending.size()));
            List<String> texts = batch.stream().map(ChunkRow::content).toList();
            List<float[]> vectors = client.embedDocuments(texts);

            for (int j = 0; j < batch.size(); j++) {
                ChunkRow row = batch.get(j);
                String vectorLiteral = formatPgVector(vectors.get(j));
                jdbcTemplate.update(
                        """
                        UPDATE chunks
                           SET embedding = ?::vector,
                               embedding_model = ?,
                               embedding_model_version = ?
                         WHERE id = ?
                        """,
                        vectorLiteral,
                        client.modelName(),
                        client.modelVersion(),
                        row.id()
                );
                embeddedCount++;
            }
        }

        long elapsedMs = System.currentTimeMillis() - startMs;
        return new EmbedSummary(totalActive, skipped, embeddedCount, elapsedMs);
    }

    public List<ChunkSearchHit> searchTopK(
            Long sourceId,
            float[] queryVector,
            String modelName,
            String modelVersion,
            int dimensions,
            int topK
    ) {
        if (sourceId == null) {
            throw new IllegalArgumentException("sourceId must not be null");
        }
        if (topK <= 0) {
            throw new IllegalArgumentException("topK must be positive");
        }
        String queryLiteral = formatPgVector(queryVector);

        return jdbcTemplate.query(
                """
                SELECT id, chunk_index, page_number, clause_ref, content,
                       (embedding <=> ?::vector) AS cosine_distance,
                       (1 - (embedding <=> ?::vector)) AS cosine_similarity
                FROM chunks
                WHERE source_id = ?
                  AND superseded = FALSE
                  AND embedding IS NOT NULL
                  AND embedding_model = ?
                  AND embedding_model_version = ?
                  AND vector_dims(embedding) = ?
                ORDER BY embedding <=> ?::vector ASC
                LIMIT ?
                """,
                (rs, rowNum) -> new ChunkSearchHit(
                        rs.getLong("id"),
                        rs.getInt("chunk_index"),
                        rs.getInt("page_number"),
                        rs.getString("clause_ref"),
                        rs.getDouble("cosine_distance"),
                        rs.getDouble("cosine_similarity"),
                        rs.getString("content")
                ),
                queryLiteral,
                queryLiteral,
                sourceId,
                modelName,
                modelVersion,
                dimensions,
                queryLiteral,
                topK
        );
    }

    public static String formatPgVector(float[] vector) {
        if (vector == null || vector.length == 0) {
            throw new IllegalArgumentException("vector must not be null or empty");
        }
        StringBuilder sb = new StringBuilder(vector.length * 10 + 2);
        sb.append('[');
        for (int i = 0; i < vector.length; i++) {
            float v = vector[i];
            if (!Float.isFinite(v)) {
                throw new IllegalArgumentException("vector contains non-finite value at index " + i);
            }
            if (i > 0) {
                sb.append(',');
            }
            sb.append(String.format(Locale.ROOT, "%.7f", v));
        }
        sb.append(']');
        return sb.toString();
    }
}
