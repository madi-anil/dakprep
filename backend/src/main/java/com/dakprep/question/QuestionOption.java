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

@Entity
@Table(name = "question_options")
public class QuestionOption {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "question_id", nullable = false)
    private Question question;

    @Enumerated(EnumType.STRING)
    @Column(name = "option_label", nullable = false, length = 1, columnDefinition = "VARCHAR(1)")
    private OptionLabel optionLabel;

    @Column(name = "option_text", nullable = false, columnDefinition = "TEXT")
    private String optionText;

    @Column(name = "is_correct", nullable = false)
    private boolean correct;

    @Column(name = "explanation", nullable = false, columnDefinition = "TEXT")
    private String explanation;

    @Enumerated(EnumType.STRING)
    @Column(name = "approval_status", nullable = false, columnDefinition = "TEXT")
    private OptionApprovalStatus approvalStatus = OptionApprovalStatus.PENDING;

    protected QuestionOption() {
    }

    public QuestionOption(
            OptionLabel optionLabel,
            String optionText,
            boolean correct,
            String explanation,
            OptionApprovalStatus approvalStatus
    ) {
        this.optionLabel = optionLabel;
        this.optionText = optionText;
        this.correct = correct;
        this.explanation = explanation;
        this.approvalStatus = approvalStatus == null ? OptionApprovalStatus.PENDING : approvalStatus;
    }

    void attachTo(Question question) {
        this.question = question;
    }

    public void updateApprovalStatus(OptionApprovalStatus approvalStatus) {
        this.approvalStatus = approvalStatus;
    }

    public Long getId() {
        return id;
    }

    public Question getQuestion() {
        return question;
    }

    public OptionLabel getOptionLabel() {
        return optionLabel;
    }

    public String getOptionText() {
        return optionText;
    }

    public boolean isCorrect() {
        return correct;
    }

    public String getExplanation() {
        return explanation;
    }

    public OptionApprovalStatus getApprovalStatus() {
        return approvalStatus;
    }
}
