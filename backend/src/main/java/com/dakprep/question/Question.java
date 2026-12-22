package com.dakprep.question;

import com.dakprep.fact.VerifiedFact;
import jakarta.persistence.CascadeType;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Domain entity for MCQs.
 * Enforces separation between difficulty_level (1..3) and reading_level (SIMPLE, STANDARD, ADVANCED).
 */
@Entity
@Table(name = "questions")
public class Question {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "rule_id")
    private VerifiedFact rule;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "question_tracks", joinColumns = @JoinColumn(name = "question_id"))
    @Enumerated(EnumType.STRING)
    @Column(name = "track", nullable = false, columnDefinition = "TEXT")
    private Set<ExamTrack> tracks = EnumSet.noneOf(ExamTrack.class);

    @Column(name = "circle", columnDefinition = "TEXT")
    private String circle;

    @Convert(converter = LanguageCodeConverter.class)
    @Column(name = "language", nullable = false, length = 2)
    private LanguageCode language;

    @Column(name = "difficulty_level", nullable = false)
    private int difficultyLevel;

    @Enumerated(EnumType.STRING)
    @Column(name = "reading_level", nullable = false, columnDefinition = "TEXT")
    private ReadingLevel readingLevel;

    @Column(name = "stem", nullable = false, columnDefinition = "TEXT")
    private String stem;

    @Column(name = "citation_doc", nullable = false, columnDefinition = "TEXT")
    private String citationDoc;

    @Column(name = "citation_clause", nullable = false, columnDefinition = "TEXT")
    private String citationClause;

    @Column(name = "citation_page", nullable = false)
    private int citationPage;

    @Column(name = "citation_url", nullable = false, columnDefinition = "TEXT")
    private String citationUrl;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, columnDefinition = "TEXT")
    private QuestionStatus status = QuestionStatus.DRAFT;

    @OneToMany(mappedBy = "question", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<QuestionOption> options = new ArrayList<>();

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt = Instant.now();

    protected Question() {
    }

    public Question(
            VerifiedFact rule,
            Collection<ExamTrack> tracks,
            String circle,
            LanguageCode language,
            int difficultyLevel,
            ReadingLevel readingLevel,
            String stem,
            String citationDoc,
            String citationClause,
            int citationPage,
            String citationUrl
    ) {
        if (tracks == null || tracks.isEmpty()) {
            throw new IllegalArgumentException("Question must map to at least one exam track");
        }
        if (difficultyLevel < 1 || difficultyLevel > 3) {
            throw new IllegalArgumentException("difficultyLevel must be between 1 and 3");
        }
        if (readingLevel == null) {
            throw new IllegalArgumentException("readingLevel must not be null");
        }
        if (citationPage < 1) {
            throw new IllegalArgumentException("citationPage must be >= 1");
        }
        this.rule = rule;
        this.tracks = EnumSet.copyOf(tracks);
        this.circle = (circle == null || circle.isBlank()) ? null : circle.trim();
        this.language = language;
        this.difficultyLevel = difficultyLevel;
        this.readingLevel = readingLevel;
        this.stem = stem;
        this.citationDoc = citationDoc;
        this.citationClause = citationClause;
        this.citationPage = citationPage;
        this.citationUrl = citationUrl;
        this.status = QuestionStatus.DRAFT;
        this.createdAt = Instant.now();
        this.updatedAt = this.createdAt;
    }

    public void addOption(QuestionOption option) {
        option.attachTo(this);
        this.options.add(option);
    }

    public void updateStatus(QuestionStatus newStatus) {
        this.status = newStatus;
        this.updatedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public VerifiedFact getRule() {
        return rule;
    }

    public Set<ExamTrack> getTracks() {
        return Collections.unmodifiableSet(tracks);
    }

    public String getCircle() {
        return circle;
    }

    public LanguageCode getLanguage() {
        return language;
    }

    public int getDifficultyLevel() {
        return difficultyLevel;
    }

    public ReadingLevel getReadingLevel() {
        return readingLevel;
    }

    public String getStem() {
        return stem;
    }

    public String getCitationDoc() {
        return citationDoc;
    }

    public String getCitationClause() {
        return citationClause;
    }

    public int getCitationPage() {
        return citationPage;
    }

    public String getCitationUrl() {
        return citationUrl;
    }

    public QuestionStatus getStatus() {
        return status;
    }

    public List<QuestionOption> getOptions() {
        return Collections.unmodifiableList(options);
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
