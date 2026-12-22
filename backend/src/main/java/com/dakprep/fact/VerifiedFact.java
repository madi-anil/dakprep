package com.dakprep.fact;

import com.dakprep.source.SourceDocument;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.Instant;

@Entity
@Table(name = "verified_facts")
public class VerifiedFact {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "rule_code", nullable = false, unique = true, columnDefinition = "TEXT")
    private String ruleCode;

    @Column(name = "title", nullable = false, columnDefinition = "TEXT")
    private String title;

    @Column(name = "summary", nullable = false, columnDefinition = "TEXT")
    private String summary;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "source_id", nullable = false)
    private SourceDocument source;

    @Column(name = "clause_ref", nullable = false, columnDefinition = "TEXT")
    private String clauseRef;

    @Column(name = "page_number", nullable = false)
    private int pageNumber;

    @Column(name = "verifier_1", columnDefinition = "TEXT")
    private String verifier1;

    @Column(name = "verifier_2", columnDefinition = "TEXT")
    private String verifier2;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, columnDefinition = "TEXT")
    private VerifiedFactStatus status = VerifiedFactStatus.DRAFT;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    protected VerifiedFact() {
    }

    public VerifiedFact(
            String ruleCode,
            String title,
            String summary,
            SourceDocument source,
            String clauseRef,
            int pageNumber
    ) {
        this.ruleCode = ruleCode;
        this.title = title;
        this.summary = summary;
        this.source = source;
        this.clauseRef = clauseRef;
        this.pageNumber = pageNumber;
        this.status = VerifiedFactStatus.DRAFT;
        this.updatedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public String getRuleCode() {
        return ruleCode;
    }

    public String getTitle() {
        return title;
    }

    public String getSummary() {
        return summary;
    }

    public SourceDocument getSource() {
        return source;
    }

    public String getClauseRef() {
        return clauseRef;
    }

    public int getPageNumber() {
        return pageNumber;
    }

    public String getVerifier1() {
        return verifier1;
    }

    public String getVerifier2() {
        return verifier2;
    }

    public VerifiedFactStatus getStatus() {
        return status;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    void recordApproval(String verifierId) {
        if (verifierId == null || verifierId.isBlank()) {
            throw new IllegalArgumentException("verifierId must not be blank");
        }
        String normalized = verifierId.trim();
        if (this.status == VerifiedFactStatus.REJECTED) {
            throw new IllegalStateException("Cannot approve a REJECTED rule without resetting it to DRAFT");
        }
        if (this.verifier1 != null && this.verifier1.equalsIgnoreCase(normalized)) {
            throw new IllegalStateException("Same verifier cannot approve a rule twice: " + normalized);
        }
        if (this.verifier2 != null && this.verifier2.equalsIgnoreCase(normalized)) {
            throw new IllegalStateException("Same verifier cannot approve a rule twice: " + normalized);
        }

        if (this.verifier1 == null) {
            this.verifier1 = normalized;
        } else if (this.verifier2 == null) {
            this.verifier2 = normalized;
            this.status = VerifiedFactStatus.VERIFIED;
        } else {
            throw new IllegalStateException("Rule already has two distinct verifiers");
        }
        this.updatedAt = Instant.now();
    }

    void recordRejection(String verifierId) {
        if (verifierId == null || verifierId.isBlank()) {
            throw new IllegalArgumentException("verifierId must not be blank");
        }
        String normalized = verifierId.trim();
        if (this.verifier1 == null) {
            this.verifier1 = normalized;
        } else if (this.verifier2 == null && !this.verifier1.equalsIgnoreCase(normalized)) {
            this.verifier2 = normalized;
        }
        this.status = VerifiedFactStatus.REJECTED;
        this.updatedAt = Instant.now();
    }

    void applyAmendment(String title, String summary, String clauseRef, int pageNumber) {
        this.title = title;
        this.summary = summary;
        this.clauseRef = clauseRef;
        this.pageNumber = pageNumber;
        this.verifier1 = null;
        this.verifier2 = null;
        this.status = VerifiedFactStatus.DRAFT;
        this.updatedAt = Instant.now();
    }

    void markSuperseded() {
        this.status = VerifiedFactStatus.SUPERSEDED;
        this.updatedAt = Instant.now();
    }
}
