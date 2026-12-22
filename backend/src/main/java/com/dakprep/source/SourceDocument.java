package com.dakprep.source;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "sources")
public class SourceDocument {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "file_name", nullable = false, columnDefinition = "TEXT")
    private String fileName;

    @Column(name = "document_title", nullable = false, columnDefinition = "TEXT")
    private String documentTitle;

    @Column(name = "official_url", nullable = false, columnDefinition = "TEXT")
    private String officialUrl;

    @Column(name = "issue_date")
    private LocalDate issueDate;

    @Column(name = "doc_version", columnDefinition = "TEXT")
    private String docVersion;

    @Column(name = "sha256_hash", nullable = false, unique = true, length = 64)
    private String sha256Hash;

    @Column(name = "ingested_at", nullable = false)
    private Instant ingestedAt = Instant.now();

    protected SourceDocument() {
    }

    public SourceDocument(
            String fileName,
            String documentTitle,
            String officialUrl,
            LocalDate issueDate,
            String docVersion,
            String sha256Hash
    ) {
        this.fileName = fileName;
        this.documentTitle = documentTitle;
        this.officialUrl = officialUrl;
        this.issueDate = issueDate;
        this.docVersion = docVersion;
        this.sha256Hash = sha256Hash;
        this.ingestedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public String getFileName() {
        return fileName;
    }

    public String getDocumentTitle() {
        return documentTitle;
    }

    public String getOfficialUrl() {
        return officialUrl;
    }

    public LocalDate getIssueDate() {
        return issueDate;
    }

    public String getDocVersion() {
        return docVersion;
    }

    public String getSha256Hash() {
        return sha256Hash;
    }

    public Instant getIngestedAt() {
        return ingestedAt;
    }
}
