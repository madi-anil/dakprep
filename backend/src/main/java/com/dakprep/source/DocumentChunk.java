package com.dakprep.source;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Raw chunk stored internally for retrieval & grounding.
 * Must NEVER be exposed in student-facing DTOs.
 * Untyped pgvector column `embedding` is intentionally handled via JDBC/SQL until Step 5 locks dimensions.
 */
@Entity
@Table(name = "chunks")
public class DocumentChunk {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "source_id", nullable = false)
    private SourceDocument source;

    @Column(name = "chunk_index", nullable = false)
    private int chunkIndex;

    @Column(name = "page_number", nullable = false)
    private int pageNumber;

    @Column(name = "clause_ref", columnDefinition = "TEXT")
    private String clauseRef;

    @Column(name = "content", nullable = false, columnDefinition = "TEXT")
    private String content;

    @Column(name = "chunk_hash", nullable = false, length = 64)
    private String chunkHash;

    @Column(name = "embedding_model", columnDefinition = "TEXT")
    private String embeddingModel;

    @Column(name = "embedding_model_version", columnDefinition = "TEXT")
    private String embeddingModelVersion;

    @Column(name = "superseded", nullable = false)
    private boolean superseded;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    protected DocumentChunk() {
    }

    public DocumentChunk(
            SourceDocument source,
            int chunkIndex,
            int pageNumber,
            String clauseRef,
            String content,
            String chunkHash
    ) {
        this.source = source;
        this.chunkIndex = chunkIndex;
        this.pageNumber = pageNumber;
        this.clauseRef = clauseRef;
        this.content = content;
        this.chunkHash = chunkHash;
        this.superseded = false;
        this.createdAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public SourceDocument getSource() {
        return source;
    }

    public int getChunkIndex() {
        return chunkIndex;
    }

    public int getPageNumber() {
        return pageNumber;
    }

    public String getClauseRef() {
        return clauseRef;
    }

    public String getContent() {
        return content;
    }

    public String getChunkHash() {
        return chunkHash;
    }

    public String getEmbeddingModel() {
        return embeddingModel;
    }

    public String getEmbeddingModelVersion() {
        return embeddingModelVersion;
    }

    public boolean isSuperseded() {
        return superseded;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void markSuperseded() {
        this.superseded = true;
    }
}
