package com.dakprep.question;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class QuestionVerificationService {

    private final QuestionRepository questionRepository;
    private final QuestionReviewRepository questionReviewRepository;

    public QuestionVerificationService(
            QuestionRepository questionRepository,
            QuestionReviewRepository questionReviewRepository
    ) {
        this.questionRepository = questionRepository;
        this.questionReviewRepository = questionReviewRepository;
    }

    /**
     * Records one checker's independent review and recomputes the question's status.
     * Invariants:
     * - Duplicate review by the same checker is rejected.
     * - Rejection by either checker immediately sets status = REJECTED.
     * - Status becomes VERIFIED only when 2 distinct checkers approve (quoting the clause),
     *   question has >= 1 track, exactly 4 options (A..D), exactly 1 correct, and all 4 options APPROVED.
     */
    @Transactional
    public Question recordReview(
            Long questionId,
            String checkerId,
            ReviewDecision decision,
            String quotedClause,
            String comments
    ) {
        if (checkerId == null || checkerId.isBlank()) {
            throw new IllegalArgumentException("checkerId must not be blank");
        }
        if (decision == null) {
            throw new IllegalArgumentException("decision must not be null");
        }

        String normalizedChecker = checkerId.trim();
        String normalizedClause = quotedClause == null ? null : quotedClause.trim();
        if (decision == ReviewDecision.APPROVED && (normalizedClause == null || normalizedClause.isEmpty())) {
            throw new IllegalArgumentException("APPROVED review must include a quoted official clause");
        }

        Question question = questionRepository.findById(questionId)
                .orElseThrow(() -> new IllegalArgumentException("Question not found: " + questionId));

        if (questionReviewRepository.existsByQuestionIdAndCheckerIdIgnoreCase(questionId, normalizedChecker)) {
            throw new IllegalStateException(
                    "Checker '" + normalizedChecker + "' has already reviewed question " + questionId
            );
        }

        QuestionReview review = new QuestionReview(
                question,
                normalizedChecker,
                decision,
                normalizedClause,
                comments
        );
        questionReviewRepository.save(review);

        List<QuestionReview> allReviews = questionReviewRepository.findByQuestionIdOrderByReviewedAtAsc(questionId);
        QuestionStatus nextStatus = evaluateStatus(question, allReviews);
        question.updateStatus(nextStatus);
        return questionRepository.save(question);
    }

    /**
     * Pure status evaluation matching all Phase 2 verification invariants.
     */
    public QuestionStatus evaluateStatus(Question question, List<QuestionReview> reviews) {
        boolean anyReviewRejected = reviews.stream()
                .anyMatch(r -> r.getDecision() == ReviewDecision.REJECTED);
        boolean anyOptionRejected = question.getOptions().stream()
                .anyMatch(opt -> opt.getApprovalStatus() == OptionApprovalStatus.REJECTED);

        if (anyReviewRejected || anyOptionRejected) {
            return QuestionStatus.REJECTED;
        }

        Set<String> distinctApprovers = reviews.stream()
                .filter(r -> r.getDecision() == ReviewDecision.APPROVED)
                .filter(r -> r.getQuotedClause() != null && !r.getQuotedClause().isBlank())
                .map(r -> r.getCheckerId().trim().toLowerCase(Locale.ROOT))
                .collect(Collectors.toSet());

        if (distinctApprovers.size() >= 2 && meetsStructuralVerificationRules(question)) {
            return QuestionStatus.VERIFIED;
        }

        return question.getStatus() == QuestionStatus.NEEDS_REVERIFICATION
                ? QuestionStatus.NEEDS_REVERIFICATION
                : QuestionStatus.DRAFT;
    }

    public boolean meetsStructuralVerificationRules(Question question) {
        if (question.getTracks().isEmpty()) {
            return false;
        }
        List<QuestionOption> options = question.getOptions();
        if (options.size() != 4) {
            return false;
        }

        Set<OptionLabel> labels = EnumSet.noneOf(OptionLabel.class);
        long correctCount = 0;
        boolean allApproved = true;
        for (QuestionOption option : options) {
            labels.add(option.getOptionLabel());
            if (option.isCorrect()) {
                correctCount++;
            }
            if (option.getApprovalStatus() != OptionApprovalStatus.APPROVED) {
                allApproved = false;
            }
        }
        return labels.equals(EnumSet.allOf(OptionLabel.class)) && correctCount == 1 && allApproved;
    }

    @Transactional
    public int flagNeedsReverificationByRuleId(Long ruleId) {
        if (ruleId == null) {
            throw new IllegalArgumentException("ruleId must not be null");
        }
        return questionRepository.markNeedsReverificationByRuleId(ruleId, Instant.now());
    }
}
