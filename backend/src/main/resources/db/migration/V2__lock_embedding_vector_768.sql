-- Locked after Step 5 bilingual (EN + HI) retrieval evaluation passed:
-- gemini-embedding-001 @ 768 dims (RETRIEVAL_DOCUMENT / RETRIEVAL_QUERY, cosine distance <=>)
-- EN Top-5: 12/12 (100.0%), HI Top-5: 12/12 (100.0%), Page Top-1: 9/12 (75.0%) for both EN and HI.
ALTER TABLE chunks
    ALTER COLUMN embedding TYPE vector(768);

CREATE INDEX idx_chunks_embedding_hnsw
    ON chunks USING hnsw (embedding vector_cosine_ops);
