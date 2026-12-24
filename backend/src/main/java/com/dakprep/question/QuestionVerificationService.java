package com.dakprep.question;

import com.dakprep.ingest.ManifestEntry;
import com.dakprep.pyq.CheckerStatus;
import com.dakprep.pyq.ExtractionMethod;
import com.dakprep.pyq.PyqIngestionPolicyValidator;
import com.dakprep.pyq.PyqValidationResult;
import com.dakprep.pyq.SourceOriginType;
import com.dakprep.pyq.StalenessFlag;
import com.dakprep.pyq.VerifiedQuestionCandidate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class QuestionVerificationService {

    private final QuestionRepository questionRepository;
    private final QuestionReviewRepository questionReviewRepository;
    private final PyqIngestionPolicyValidator policyValidator;

    public QuestionVerificationService(
            QuestionRepository questionRepository,
            QuestionReviewRepository questionReviewRepository
    ) {
        this(questionRepository, questionReviewRepository, null);
    }

    @Autowired
    public QuestionVerificationService(
            QuestionRepository questionRepository,
            QuestionReviewRepository questionReviewRepository,
            PyqIngestionPolicyValidator policyValidator
    ) {
        this.questionRepository = questionRepository;
        this.questionReviewRepository = questionReviewRepository;
        this.policyValidator = policyValidator;
    }

    public boolean hasReview(Long questionId, String checkerId) {
        if (questionId == null || checkerId == null || checkerId.isBlank()) {
            return false;
        }
        return questionReviewRepository.existsByQuestionIdAndCheckerIdIgnoreCase(questionId, checkerId.trim());
    }

    /**
     * Records one checker's independent review and recomputes the question's status.
     * Invariants:
     * - Duplicate review by the same checker is rejected.
     * - Rejection by either checker immediately sets status = REJECTED.
     * - Status becomes VERIFIED only when 2 distinct checkers approve (quoting the clause),
     *   question has >= 1 track, exactly 4 options (A..D), exactly 1 correct, all 4 options APPROVED,
     *   and {@link PyqIngestionPolicyValidator} (when wired) approves the candidate.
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

        List<QuestionReview> simulatedReviews = new ArrayList<>(
                questionReviewRepository.findByQuestionIdOrderByReviewedAtAsc(questionId)
        );
        simulatedReviews.add(review);
        QuestionStatus nextStatus = evaluateStatus(question, simulatedReviews);
        if (nextStatus == QuestionStatus.VERIFIED && policyValidator != null) {
            enforceIngestionPolicy(question);
        }

        questionReviewRepository.save(review);
        question.updateStatus(nextStatus);
        return questionRepository.save(question);
    }

    /**
     * Checks whether applying {@code pendingReviews} would promote {@code question} to VERIFIED
     * and violate {@link PyqIngestionPolicyValidator}, without persisting reviews or marking the
     * surrounding transaction rollback-only.
     */
    public Optional<PyqValidationResult> validatePolicyIfPromoting(
            Question question,
            List<QuestionReview> pendingReviews
    ) {
        if (policyValidator == null || question == null || pendingReviews == null || pendingReviews.isEmpty()) {
            return Optional.empty();
        }
        List<QuestionReview> simulatedReviews = new ArrayList<>(
                questionReviewRepository.findByQuestionIdOrderByReviewedAtAsc(question.getId())
        );
        simulatedReviews.addAll(pendingReviews);
        if (evaluateStatus(question, simulatedReviews) != QuestionStatus.VERIFIED) {
            return Optional.empty();
        }
        PyqValidationResult result = evaluateIngestionPolicy(question);
        return result.eligible() ? Optional.empty() : Optional.of(result);
    }

    private void enforceIngestionPolicy(Question question) {
        PyqValidationResult result = evaluateIngestionPolicy(question);
        if (!result.eligible()) {
            throw new IllegalStateException(
                    "Question " + question.getId() + " failed PYQ ingestion policy validation: "
                            + result.rejectionCodes() + " — " + result.reasons()
            );
        }
    }

    private PyqValidationResult evaluateIngestionPolicy(Question question) {
        StringBuilder combinedText = new StringBuilder();
        if (question.getStem() != null) {
            combinedText.append(question.getStem()).append(' ');
        }
        for (QuestionOption option : question.getOptions()) {
            if (option.getOptionText() != null) {
                combinedText.append(option.getOptionText()).append(' ');
            }
            if (option.getExplanation() != null) {
                combinedText.append(option.getExplanation()).append(' ');
            }
        }
        Optional<ManifestEntry> entryOpt = policyValidator.findManifestEntry(question.getCitationDoc());
        LocalDate ruleEffectiveDate = entryOpt.map(ManifestEntry::issueDate).orElse(null);
        String manifestSha256 = entryOpt.map(ManifestEntry::sha256Hash).orElse("");

        VerifiedQuestionCandidate candidate = new VerifiedQuestionCandidate(
                question.getCitationDoc(),
                question.getCitationClause(),
                question.getCitationPage(),
                ruleEffectiveDate,
                1.0,
                CheckerStatus.VERIFIED,
                SourceOriginType.OFFICIAL_DOP_GOV_IN,
                question.getCitationUrl(),
                manifestSha256,
                StalenessFlag.NONE,
                Set.of(),
                null,
                combinedText.toString(),
                question.getLanguage() == null ? "en" : question.getLanguage().getCode(),
                ExtractionMethod.PDFBOX_TEXT,
                LocalDate.now(),
                Set.of(),
                false,
                null
        );

        return policyValidator.validateForVerifiedBank(candidate);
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
