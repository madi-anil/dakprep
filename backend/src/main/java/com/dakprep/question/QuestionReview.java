package com.dakprep.question;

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
@Table(name = "question_reviews")
public class QuestionReview {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "question_id", nullable = false)
    private Question question;

    @Column(name = "checker_id", nullable = false, columnDefinition = "TEXT")
    private String checkerId;

    @Enumerated(EnumType.STRING)
    @Column(name = "decision", nullable = false, columnDefinition = "TEXT")
    private ReviewDecision decision;

    @Column(name = "quoted_clause", columnDefinition = "TEXT")
    private String quotedClause;

    @Column(name = "comments", columnDefinition = "TEXT")
    private String comments;

    @Column(name = "reviewed_at", nullable = false)
    private Instant reviewedAt = Instant.now();

    protected QuestionReview() {
    }

    public QuestionReview(
            Question question,
            String checkerId,
            ReviewDecision decision,
            String quotedClause,
            String comments
    ) {
        this.question = question;
        this.checkerId = checkerId;
        this.decision = decision;
        this.quotedClause = quotedClause;
        this.comments = comments;
        this.reviewedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public Question getQuestion() {
        return question;
    }

    public String getCheckerId() {
        return checkerId;
    }

    public ReviewDecision getDecision() {
        return decision;
    }

    public String getQuotedClause() {
        return quotedClause;
    }

    public String getComments() {
        return comments;
    }

    public Instant getReviewedAt() {
        return reviewedAt;
    }
}
