package com.dakprep.question;

import com.dakprep.ingest.ManifestEntry;
import com.dakprep.pyq.ManifestIndex;
import com.dakprep.pyq.PyqIngestionPolicyValidator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class QuestionVerificationServiceTest {

    @Mock
    private QuestionRepository questionRepository;

    @Mock
    private QuestionReviewRepository questionReviewRepository;

    private QuestionVerificationService service;

    @BeforeEach
    void setUp() {
        service = new QuestionVerificationService(questionRepository, questionReviewRepository);
    }

    private Question buildValidQuestion(OptionApprovalStatus dStatus, boolean secondCorrect) {
        Question q = new Question(
                null,
                Set.of(ExamTrack.MTS, ExamTrack.POSTMAN_MG),
                "Maharashtra",
                LanguageCode.EN,
                2,
                ReadingLevel.SIMPLE,
                "Sample stem?",
                "POSB CBS Manual, 2026 Part-I",
                "Rule 12(1)",
                14,
                "https://www.indiapost.gov.in/documents/guidelines"
        );
        q.addOption(new QuestionOption(OptionLabel.A, "Opt A", true, "Reason A", OptionApprovalStatus.APPROVED));
        q.addOption(new QuestionOption(OptionLabel.B, "Opt B", secondCorrect, "Reason B", OptionApprovalStatus.APPROVED));
        q.addOption(new QuestionOption(OptionLabel.C, "Opt C", false, "Reason C", OptionApprovalStatus.APPROVED));
        q.addOption(new QuestionOption(OptionLabel.D, "Opt D", false, "Reason D", dStatus));
        return q;
    }

    @Test
    void singleCheckerApprovalRemainsDraft() {
        Question q = buildValidQuestion(OptionApprovalStatus.APPROVED, false);
        List<QuestionReview> stored = new ArrayList<>();

        when(questionRepository.findById(1L)).thenReturn(Optional.of(q));
        when(questionReviewRepository.existsByQuestionIdAndCheckerIdIgnoreCase(1L, "checker_a")).thenReturn(false);
        when(questionReviewRepository.save(any(QuestionReview.class))).thenAnswer(inv -> {
            QuestionReview r = inv.getArgument(0);
            stored.add(r);
            return r;
        });
        when(questionReviewRepository.findByQuestionIdOrderByReviewedAtAsc(1L)).thenReturn(stored);
        when(questionRepository.save(any(Question.class))).thenAnswer(inv -> inv.getArgument(0));

        Question result = service.recordReview(1L, "checker_a", ReviewDecision.APPROVED, "Rule 12(1)", "ok");
        assertThat(result.getStatus()).isEqualTo(QuestionStatus.DRAFT);
    }

    @Test
    void twoDistinctCheckersApproveValidQuestionToVerified() {
        Question q = buildValidQuestion(OptionApprovalStatus.APPROVED, false);
        List<QuestionReview> stored = new ArrayList<>();

        when(questionRepository.findById(1L)).thenReturn(Optional.of(q));
        when(questionReviewRepository.existsByQuestionIdAndCheckerIdIgnoreCase(1L, "checker_a")).thenReturn(false);
        when(questionReviewRepository.existsByQuestionIdAndCheckerIdIgnoreCase(1L, "checker_b")).thenReturn(false);
        when(questionReviewRepository.save(any(QuestionReview.class))).thenAnswer(inv -> {
            QuestionReview r = inv.getArgument(0);
            stored.add(r);
            return r;
        });
        when(questionReviewRepository.findByQuestionIdOrderByReviewedAtAsc(1L)).thenReturn(stored);
        when(questionRepository.save(any(Question.class))).thenAnswer(inv -> inv.getArgument(0));

        service.recordReview(1L, "checker_a", ReviewDecision.APPROVED, "Rule 12(1)", "ok");
        Question result = service.recordReview(1L, "checker_b", ReviewDecision.APPROVED, "Rule 12(1)", "confirmed");
        assertThat(result.getStatus()).isEqualTo(QuestionStatus.VERIFIED);
    }

    @Test
    void duplicateCheckerIsRejected() {
        Question q = buildValidQuestion(OptionApprovalStatus.APPROVED, false);
        when(questionRepository.findById(1L)).thenReturn(Optional.of(q));
        when(questionReviewRepository.existsByQuestionIdAndCheckerIdIgnoreCase(1L, "checker_a")).thenReturn(true);

        assertThatThrownBy(() -> service.recordReview(1L, "checker_a", ReviewDecision.APPROVED, "Rule 12(1)", "again"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("already reviewed");
    }

    @Test
    void approvalWithoutQuotedClauseIsRejected() {
        assertThatThrownBy(() -> service.recordReview(1L, "checker_a", ReviewDecision.APPROVED, "   ", "missing clause"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("quoted official clause");
    }

    @Test
    void rejectionBySecondCheckerTransitionsToRejected() {
        Question q = buildValidQuestion(OptionApprovalStatus.APPROVED, false);
        List<QuestionReview> stored = new ArrayList<>();

        when(questionRepository.findById(1L)).thenReturn(Optional.of(q));
        when(questionReviewRepository.existsByQuestionIdAndCheckerIdIgnoreCase(1L, "checker_a")).thenReturn(false);
        when(questionReviewRepository.existsByQuestionIdAndCheckerIdIgnoreCase(1L, "checker_b")).thenReturn(false);
        when(questionReviewRepository.save(any(QuestionReview.class))).thenAnswer(inv -> {
            QuestionReview r = inv.getArgument(0);
            stored.add(r);
            return r;
        });
        when(questionReviewRepository.findByQuestionIdOrderByReviewedAtAsc(1L)).thenReturn(stored);
        when(questionRepository.save(any(Question.class))).thenAnswer(inv -> inv.getArgument(0));

        service.recordReview(1L, "checker_a", ReviewDecision.APPROVED, "Rule 12(1)", "ok");
        Question result = service.recordReview(1L, "checker_b", ReviewDecision.REJECTED, "Rule 12(2)", "wrong limit");
        assertThat(result.getStatus()).isEqualTo(QuestionStatus.REJECTED);
    }

    @Test
    void pendingOptionPreventsVerifiedStatusEvenWithTwoApprovals() {
        Question q = buildValidQuestion(OptionApprovalStatus.PENDING, false);
        List<QuestionReview> reviews = List.of(
                new QuestionReview(q, "checker_a", ReviewDecision.APPROVED, "Rule 12(1)", null),
                new QuestionReview(q, "checker_b", ReviewDecision.APPROVED, "Rule 12(1)", null)
        );

        assertThat(service.evaluateStatus(q, reviews)).isEqualTo(QuestionStatus.DRAFT);
    }

    @Test
    void rejectedOptionForcesRejectedStatus() {
        Question q = buildValidQuestion(OptionApprovalStatus.REJECTED, false);
        List<QuestionReview> reviews = List.of(
                new QuestionReview(q, "checker_a", ReviewDecision.APPROVED, "Rule 12(1)", null),
                new QuestionReview(q, "checker_b", ReviewDecision.APPROVED, "Rule 12(1)", null)
        );

        assertThat(service.evaluateStatus(q, reviews)).isEqualTo(QuestionStatus.REJECTED);
    }

    @Test
    void twoCorrectOptionsPreventVerifiedStatus() {
        Question q = buildValidQuestion(OptionApprovalStatus.APPROVED, true);
        List<QuestionReview> reviews = List.of(
                new QuestionReview(q, "checker_a", ReviewDecision.APPROVED, "Rule 12(1)", null),
                new QuestionReview(q, "checker_b", ReviewDecision.APPROVED, "Rule 12(1)", null)
        );

        assertThat(service.evaluateStatus(q, reviews)).isEqualTo(QuestionStatus.DRAFT);
    }

    @Test
    void questionRejectsInvalidDifficultyAndEmptyTracks() {
        assertThatThrownBy(() -> new Question(
                null,
                Set.of(ExamTrack.PA_SA),
                null,
                LanguageCode.HI,
                4,
                ReadingLevel.ADVANCED,
                "Stem",
                "Doc",
                "Clause",
                1,
                "https://www.indiapost.gov.in"
        )).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("difficultyLevel");

        assertThatThrownBy(() -> new Question(
                null,
                Set.of(),
                null,
                LanguageCode.HI,
                1,
                ReadingLevel.STANDARD,
                "Stem",
                "Doc",
                "Clause",
                1,
                "https://www.indiapost.gov.in"
        )).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("track");
    }

    @Test
    void wiredPolicyValidatorBlocksVerificationOnMojibakeOrMismatchedUrl() {
        ManifestEntry cbs = new ManifestEntry(
                "cbs2026 Part-I.pdf",
                "POSB CBS Manual, 2026 Part-I",
                "https://www.indiapost.gov.in/documents/guidelines",
                LocalDate.of(2026, 11, 17),
                "2026-Part-I",
                "14291118696898EA338FAE8E2D20F526DCED319AF3E38464CA766314620BD246",
                "YES",
                "Active"
        );
        QuestionVerificationService guardedService = new QuestionVerificationService(
                questionRepository,
                questionReviewRepository,
                new PyqIngestionPolicyValidator(new ManifestIndex(List.of(cbs)))
        );

        Question badQuestion = new Question(
                null,
                Set.of(ExamTrack.MTS),
                null,
                LanguageCode.HI,
                1,
                ReadingLevel.SIMPLE,
                "नामांकन \uFFFD प्रश्न?",
                "POSB CBS Manual, 2026 Part-I",
                "Rule 12",
                43,
                "https://www.indiapost.gov.in/documents/guidelines"
        );
        badQuestion.addOption(new QuestionOption(OptionLabel.A, "A", true, "r", OptionApprovalStatus.APPROVED));
        badQuestion.addOption(new QuestionOption(OptionLabel.B, "B", false, "r", OptionApprovalStatus.APPROVED));
        badQuestion.addOption(new QuestionOption(OptionLabel.C, "C", false, "r", OptionApprovalStatus.APPROVED));
        badQuestion.addOption(new QuestionOption(OptionLabel.D, "D", false, "r", OptionApprovalStatus.APPROVED));

        List<QuestionReview> stored = new ArrayList<>();
        when(questionRepository.findById(7L)).thenReturn(Optional.of(badQuestion));
        when(questionReviewRepository.existsByQuestionIdAndCheckerIdIgnoreCase(any(), any())).thenReturn(false);
        when(questionReviewRepository.save(any(QuestionReview.class))).thenAnswer(inv -> {
            QuestionReview r = inv.getArgument(0);
            stored.add(r);
            return r;
        });
        when(questionReviewRepository.findByQuestionIdOrderByReviewedAtAsc(7L)).thenReturn(stored);
        when(questionRepository.save(any(Question.class))).thenAnswer(inv -> inv.getArgument(0));

        guardedService.recordReview(7L, "checker_a", ReviewDecision.APPROVED, "Rule 12", "ok");
        assertThatThrownBy(() -> guardedService.recordReview(7L, "checker_b", ReviewDecision.APPROVED, "Rule 12", "ok"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("ERR_NON_UTF8_ENCODING");
        assertThat(stored).hasSize(1);
    }

    @Test
    void wiredPolicyValidatorAllowsPostOfficeAct2023WithTwoApprovals() {
        ManifestEntry act2023 = new ManifestEntry(
                "250875.pdf",
                "The Post Office Act, 2023 (43 of 2023, eff. 18-06-2024 via S.O. 2352(E))",
                "https://egazette.gov.in/WriteReadData/2023/250875.pdf",
                LocalDate.of(2023, 12, 24),
                "Act-43-2023",
                "2201166B121B7132D49C0196B833D7D1467729326EB8388EBDCA9EC299DB0F14",
                "YES",
                "Digital eGazette PDF"
        );
        QuestionVerificationService guardedService = new QuestionVerificationService(
                questionRepository,
                questionReviewRepository,
                new PyqIngestionPolicyValidator(new ManifestIndex(List.of(act2023)))
        );

        Question actQuestion = new Question(
                null,
                Set.of(ExamTrack.MTS),
                null,
                LanguageCode.EN,
                1,
                ReadingLevel.SIMPLE,
                "Under Section 9 of the Post Office Act, 2023, what authority is granted regarding detention?",
                act2023.documentTitle(),
                "Section 9",
                3,
                act2023.officialUrl()
        );
        actQuestion.addOption(new QuestionOption(OptionLabel.A, "A", true, "Section 9(1) interception or detention.", OptionApprovalStatus.APPROVED));
        actQuestion.addOption(new QuestionOption(OptionLabel.B, "B", false, "Reason B", OptionApprovalStatus.APPROVED));
        actQuestion.addOption(new QuestionOption(OptionLabel.C, "C", false, "Reason C", OptionApprovalStatus.APPROVED));
        actQuestion.addOption(new QuestionOption(OptionLabel.D, "D", false, "Reason D", OptionApprovalStatus.APPROVED));

        List<QuestionReview> stored = new ArrayList<>();
        when(questionRepository.findById(7L)).thenReturn(Optional.of(actQuestion));
        when(questionReviewRepository.existsByQuestionIdAndCheckerIdIgnoreCase(any(), any())).thenReturn(false);
        when(questionReviewRepository.save(any(QuestionReview.class))).thenAnswer(inv -> {
            QuestionReview r = inv.getArgument(0);
            stored.add(r);
            return r;
        });
        when(questionReviewRepository.findByQuestionIdOrderByReviewedAtAsc(7L)).thenReturn(stored);
        when(questionRepository.save(any(Question.class))).thenAnswer(inv -> inv.getArgument(0));

        guardedService.recordReview(7L, "checker_a", ReviewDecision.APPROVED, "Section 9(1)", "ok");
        Question verified = guardedService.recordReview(7L, "checker_b", ReviewDecision.APPROVED, "Section 9(1)", "ok");
        assertThat(verified.getStatus()).isEqualTo(QuestionStatus.VERIFIED);
    }

    @Test
    void wiredPolicyValidatorAllowsConfirmedGazetteIpgxWithTwoApprovals() {
        ManifestEntry eighthAmendment = new ManifestEntry(
                "278989.pdf",
                "Post Office (Eighth Amendment) Regulations, 2026 (S.O. 6905(E))",
                "https://egazette.gov.in/WriteReadData/2026/278989.pdf",
                LocalDate.of(2026, 12, 21),
                "SO-6905-E-2026",
                "07BC7BDC65CD35D0033025AE2E018F8AFFCEE7678D2B19709CB82CBCDFA6F2DC",
                "YES",
                "Digital bilingual eGazette PDF"
        );
        QuestionVerificationService guardedService = new QuestionVerificationService(
                questionRepository,
                questionReviewRepository,
                new PyqIngestionPolicyValidator(new ManifestIndex(List.of(eighthAmendment)))
        );

        Question ipgxQuestion = new Question(
                null,
                Set.of(ExamTrack.MTS),
                null,
                LanguageCode.EN,
                1,
                ReadingLevel.SIMPLE,
                "According to the Post Office (Eighth Amendment) Regulations, 2026, how is liability governed for India Post Global Express shipments?",
                eighthAmendment.documentTitle(),
                "Schedule III",
                8,
                eighthAmendment.officialUrl()
        );
        ipgxQuestion.addOption(new QuestionOption(OptionLabel.A, "A", true, "Standard Liability per Table XIV of Schedule III.", OptionApprovalStatus.APPROVED));
        ipgxQuestion.addOption(new QuestionOption(OptionLabel.B, "B", false, "Reason B", OptionApprovalStatus.APPROVED));
        ipgxQuestion.addOption(new QuestionOption(OptionLabel.C, "C", false, "Reason C", OptionApprovalStatus.APPROVED));
        ipgxQuestion.addOption(new QuestionOption(OptionLabel.D, "D", false, "Reason D", OptionApprovalStatus.APPROVED));

        List<QuestionReview> stored = new ArrayList<>();
        when(questionRepository.findById(33L)).thenReturn(Optional.of(ipgxQuestion));
        when(questionReviewRepository.existsByQuestionIdAndCheckerIdIgnoreCase(any(), any())).thenReturn(false);
        when(questionReviewRepository.save(any(QuestionReview.class))).thenAnswer(inv -> {
            QuestionReview r = inv.getArgument(0);
            stored.add(r);
            return r;
        });
        when(questionReviewRepository.findByQuestionIdOrderByReviewedAtAsc(33L)).thenReturn(stored);
        when(questionRepository.save(any(Question.class))).thenAnswer(inv -> inv.getArgument(0));

        guardedService.recordReview(33L, "checker_a", ReviewDecision.APPROVED, "Schedule III Table XIV", "ok");
        Question verified = guardedService.recordReview(33L, "checker_b", ReviewDecision.APPROVED, "Schedule III Table XIV", "ok");
        assertThat(verified.getStatus()).isEqualTo(QuestionStatus.VERIFIED);
    }

    @Test
    void wiredPolicyValidatorAllowsValidManifestedQuestionToVerify() {
        ManifestEntry cbs = new ManifestEntry(
                "cbs2026 Part-I.pdf",
                "POSB CBS Manual, 2026 Part-I",
                "https://www.indiapost.gov.in/documents/guidelines",
                LocalDate.of(2026, 11, 17),
                "2026-Part-I",
                "14291118696898EA338FAE8E2D20F526DCED319AF3E38464CA766314620BD246",
                "YES",
                "Active"
        );
        QuestionVerificationService guardedService = new QuestionVerificationService(
                questionRepository,
                questionReviewRepository,
                new PyqIngestionPolicyValidator(new ManifestIndex(List.of(cbs)))
        );

        Question validQuestion = buildValidQuestion(OptionApprovalStatus.APPROVED, false);
        List<QuestionReview> stored = new ArrayList<>();
        when(questionRepository.findById(8L)).thenReturn(Optional.of(validQuestion));
        when(questionReviewRepository.existsByQuestionIdAndCheckerIdIgnoreCase(any(), any())).thenReturn(false);
        when(questionReviewRepository.save(any(QuestionReview.class))).thenAnswer(inv -> {
            QuestionReview r = inv.getArgument(0);
            stored.add(r);
            return r;
        });
        when(questionReviewRepository.findByQuestionIdOrderByReviewedAtAsc(8L)).thenReturn(stored);
        when(questionRepository.save(any(Question.class))).thenAnswer(inv -> inv.getArgument(0));

        guardedService.recordReview(8L, "checker_a", ReviewDecision.APPROVED, "Rule 12(1)", "ok");
        Question verified = guardedService.recordReview(8L, "checker_b", ReviewDecision.APPROVED, "Rule 12(1)", "ok");
        assertThat(verified.getStatus()).isEqualTo(QuestionStatus.VERIFIED);
    }
}
