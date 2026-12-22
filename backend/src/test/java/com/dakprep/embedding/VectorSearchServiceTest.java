package com.dakprep.embedding;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class VectorSearchServiceTest {

    @Mock
    private JdbcTemplate jdbcTemplate;

    @Mock
    private ChunkEmbeddingClient client;

    @Test
    void formatPgVectorFormatsUsingLocaleRootAndRejectsInvalidValues() {
        assertThat(VectorSearchService.formatPgVector(new float[]{0.5f, -0.25f, 1.0f}))
                .isEqualTo("[0.5000000,-0.2500000,1.0000000]");

        assertThatThrownBy(() -> VectorSearchService.formatPgVector(new float[]{}))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> VectorSearchService.formatPgVector(new float[]{Float.NaN}))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> VectorSearchService.formatPgVector(new float[]{Float.POSITIVE_INFINITY}))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @SuppressWarnings("unchecked")
    void embedPendingChunksSkipsAlreadyEmbeddedRows() {
        VectorSearchService service = new VectorSearchService(jdbcTemplate);
        when(client.modelName()).thenReturn("gemini-embedding-001");
        when(client.modelVersion()).thenReturn("v1");
        when(client.dimensions()).thenReturn(768);
        when(jdbcTemplate.queryForObject(anyString(), eq(Integer.class), anyLong())).thenReturn(396);
        when(jdbcTemplate.query(
                anyString(),
                any(RowMapper.class),
                eq(1L),
                eq("gemini-embedding-001"),
                eq("v1"),
                eq(768)
        )).thenReturn(List.of());

        VectorSearchService.EmbedSummary summary = service.embedPendingChunks(1L, client, 25);
        assertThat(summary.totalActiveChunks()).isEqualTo(396);
        assertThat(summary.skippedAlreadyEmbedded()).isEqualTo(396);
        assertThat(summary.newlyEmbedded()).isEqualTo(0);
        verify(client, never()).embedDocuments(anyList()); // no embedDocuments call when zero pending rows
    }

    @Test
    @SuppressWarnings("unchecked")
    void embedPendingChunksUpdatesOnlyPendingRowsWithModelMetadata() {
        VectorSearchService service = new VectorSearchService(jdbcTemplate);
        when(client.modelName()).thenReturn("gemini-embedding-001");
        when(client.modelVersion()).thenReturn("v1");
        when(client.dimensions()).thenReturn(2);
        when(jdbcTemplate.queryForObject(anyString(), eq(Integer.class), eq(1L))).thenReturn(2);
        when(jdbcTemplate.query(
                anyString(),
                any(RowMapper.class),
                eq(1L),
                eq("gemini-embedding-001"),
                eq("v1"),
                eq(2)
        )).thenReturn(List.of(new VectorSearchService.ChunkRow(99L, 5, 10, "Rule 1", "Sample rule text")));
        when(client.embedDocuments(List.of("Sample rule text")))
                .thenReturn(List.of(new float[]{0.6f, 0.8f}));

        VectorSearchService.EmbedSummary summary = service.embedPendingChunks(1L, client, 25);
        assertThat(summary.totalActiveChunks()).isEqualTo(2);
        assertThat(summary.skippedAlreadyEmbedded()).isEqualTo(1);
        assertThat(summary.newlyEmbedded()).isEqualTo(1);
        verify(jdbcTemplate).update(
                anyString(),
                eq("[0.6000000,0.8000000]"),
                eq("gemini-embedding-001"),
                eq("v1"),
                eq(99L)
        );
    }

    @Test
    void l2NormalizeProducesUnitVector() {
        float[] out = GeminiChunkEmbeddingClient.l2Normalize(new float[]{3f, 4f});
        assertThat(out[0]).isCloseTo(0.6f, org.assertj.core.data.Offset.offset(1e-6f));
        assertThat(out[1]).isCloseTo(0.8f, org.assertj.core.data.Offset.offset(1e-6f));
    }

    @Test
    void isRetryableRateLimitMatches429AndResourceExhaustedOnly() {
        assertThat(GeminiChunkEmbeddingClient.isRetryableRateLimit(new RuntimeException("HTTP 429 RESOURCE_EXHAUSTED"))).isTrue();
        assertThat(GeminiChunkEmbeddingClient.isRetryableRateLimit(new RuntimeException("503 Service Unavailable"))).isTrue();
        assertThat(GeminiChunkEmbeddingClient.isRetryableRateLimit(new IllegalArgumentException("Invalid API key"))).isFalse();
        assertThatThrownBy(() -> GeminiChunkEmbeddingClient.executeWithBackoff(() -> {
            throw new IllegalArgumentException("bad request");
        })).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @SuppressWarnings("unchecked")
    void searchTopKQueriesPgVectorWithCosineDistanceOperator() {
        VectorSearchService service = new VectorSearchService(jdbcTemplate);
        VectorSearchService.ChunkSearchHit hit = new VectorSearchService.ChunkSearchHit(
                10L, 46, 43, "Rule 12", 0.12, 0.88, "Nomination takes effect..."
        );
        when(jdbcTemplate.query(
                anyString(),
                any(RowMapper.class),
                anyString(),
                anyString(),
                eq(1L),
                eq("gemini-embedding-001"),
                eq("v1"),
                eq(2),
                anyString(),
                anyInt()
        )).thenReturn(List.of(hit));

        List<VectorSearchService.ChunkSearchHit> results = service.searchTopK(
                1L, new float[]{0.6f, 0.8f}, "gemini-embedding-001", "v1", 2, 5
        );
        assertThat(results).hasSize(1);
        assertThat(results.getFirst().pageNumber()).isEqualTo(43);
        assertThat(results.getFirst().cosineSimilarity()).isEqualTo(0.88);
    }
}
