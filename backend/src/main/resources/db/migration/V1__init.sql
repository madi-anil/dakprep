CREATE EXTENSION IF NOT EXISTS vector;

CREATE TABLE sources (
    id BIGSERIAL PRIMARY KEY,
    file_name TEXT NOT NULL,
    document_title TEXT NOT NULL,
    official_url TEXT NOT NULL,
    issue_date DATE,
    doc_version TEXT,
    sha256_hash VARCHAR(64) NOT NULL UNIQUE CHECK (char_length(sha256_hash) = 64),
    ingested_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- Keep embedding as untyped vector (no fixed dimension or vector index)
-- until Step 5 bilingual (EN + HI) retrieval evaluation passes.
CREATE TABLE chunks (
    id BIGSERIAL PRIMARY KEY,
    source_id BIGINT NOT NULL REFERENCES sources (id),
    chunk_index INT NOT NULL CHECK (chunk_index >= 0),
    page_number INT NOT NULL CHECK (page_number >= 1),
    clause_ref TEXT,
    content TEXT NOT NULL,
    chunk_hash VARCHAR(64) NOT NULL CHECK (char_length(chunk_hash) = 64),
    embedding vector,
    embedding_model TEXT,
    embedding_model_version TEXT,
    superseded BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_chunks_source_index UNIQUE (source_id, chunk_index)
);

CREATE INDEX idx_chunks_source_page ON chunks (source_id, page_number);

CREATE TABLE verified_facts (
    id BIGSERIAL PRIMARY KEY,
    rule_code TEXT NOT NULL UNIQUE,
    title TEXT NOT NULL,
    summary TEXT NOT NULL,
    source_id BIGINT NOT NULL REFERENCES sources (id),
    clause_ref TEXT NOT NULL,
    page_number INT NOT NULL CHECK (page_number >= 1),
    verifier_1 TEXT,
    verifier_2 TEXT,
    status TEXT NOT NULL DEFAULT 'DRAFT'
        CHECK (status IN ('DRAFT', 'VERIFIED', 'REJECTED', 'SUPERSEDED')),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_verified_facts_distinct_verifiers
        CHECK (verifier_1 IS NULL OR verifier_2 IS NULL OR verifier_1 <> verifier_2),
    CONSTRAINT chk_verified_facts_verified_requires_two
        CHECK (status <> 'VERIFIED' OR (verifier_1 IS NOT NULL AND verifier_2 IS NOT NULL AND verifier_1 <> verifier_2))
);

-- difficulty_level (1..3) is strictly separate from reading_level (SIMPLE, STANDARD, ADVANCED).
CREATE TABLE questions (
    id BIGSERIAL PRIMARY KEY,
    rule_id BIGINT REFERENCES verified_facts (id),
    circle TEXT,
    language VARCHAR(2) NOT NULL CHECK (language IN ('en', 'hi', 'te', 'mr')),
    difficulty_level INT NOT NULL CHECK (difficulty_level BETWEEN 1 AND 3),
    reading_level TEXT NOT NULL CHECK (reading_level IN ('SIMPLE', 'STANDARD', 'ADVANCED')),
    stem TEXT NOT NULL,
    citation_doc TEXT NOT NULL,
    citation_clause TEXT NOT NULL,
    citation_page INT NOT NULL CHECK (citation_page >= 1),
    citation_url TEXT NOT NULL,
    status TEXT NOT NULL DEFAULT 'DRAFT'
        CHECK (status IN ('DRAFT', 'VERIFIED', 'REJECTED', 'NEEDS_REVERIFICATION')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_questions_rule_id ON questions (rule_id);
CREATE INDEX idx_questions_status ON questions (status);

-- Multi-track mapping (MTS, POSTMAN_MG, PA_SA) per question.
CREATE TABLE question_tracks (
    question_id BIGINT NOT NULL REFERENCES questions (id) ON DELETE CASCADE,
    track TEXT NOT NULL CHECK (track IN ('MTS', 'POSTMAN_MG', 'PA_SA')),
    PRIMARY KEY (question_id, track)
);

CREATE TABLE question_options (
    id BIGSERIAL PRIMARY KEY,
    question_id BIGINT NOT NULL REFERENCES questions (id) ON DELETE CASCADE,
    option_label VARCHAR(1) NOT NULL CHECK (option_label IN ('A', 'B', 'C', 'D')),
    option_text TEXT NOT NULL,
    is_correct BOOLEAN NOT NULL DEFAULT FALSE,
    explanation TEXT NOT NULL,
    approval_status TEXT NOT NULL DEFAULT 'PENDING'
        CHECK (approval_status IN ('PENDING', 'APPROVED', 'REJECTED')),
    CONSTRAINT uq_question_options_label UNIQUE (question_id, option_label)
);

CREATE UNIQUE INDEX uq_question_options_one_correct
    ON question_options (question_id)
    WHERE is_correct = TRUE;

CREATE TABLE question_reviews (
    id BIGSERIAL PRIMARY KEY,
    question_id BIGINT NOT NULL REFERENCES questions (id) ON DELETE CASCADE,
    checker_id TEXT NOT NULL,
    decision TEXT NOT NULL CHECK (decision IN ('APPROVED', 'REJECTED')),
    quoted_clause TEXT,
    comments TEXT,
    reviewed_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_question_reviews_checker UNIQUE (question_id, checker_id)
);

CREATE TABLE question_reports (
    id BIGSERIAL PRIMARY KEY,
    question_id BIGINT NOT NULL REFERENCES questions (id) ON DELETE CASCADE,
    reporter_email TEXT NOT NULL,
    reason TEXT NOT NULL,
    status TEXT NOT NULL DEFAULT 'OPEN'
        CHECK (status IN ('OPEN', 'REVIEWED', 'RESOLVED', 'DISMISSED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
