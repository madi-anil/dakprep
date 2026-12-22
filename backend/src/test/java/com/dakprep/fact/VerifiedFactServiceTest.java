package com.dakprep.fact;

import com.dakprep.question.QuestionVerificationService;
import com.dakprep.question.ReviewDecision;
import com.dakprep.source.SourceDocument;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class VerifiedFactServiceTest {

    @Mock
    private VerifiedFactRepository verifiedFactRepository;

    @Mock
    private QuestionVerificationService questionVerificationService;

    private VerifiedFactService service;

    @BeforeEach
    void setUp() {
        service = new VerifiedFactService(verifiedFactRepository, questionVerificationService);
    }

    private VerifiedFact buildFact() {
        SourceDocument source = new SourceDocument(
                "cbs2026 Part-I.pdf",
                "POSB CBS Manual, 2026 Part-I",
                "https://www.indiapost.gov.in/documents/guidelines",
                LocalDate.of(2026, 11, 17),
                "SB Order 13/2026",
                "14291118696898EA338FAE8E2D20F526DCED319AF3E38464CA766314620BD246"
        );
        return new VerifiedFact("SB-001", "Savings Minimum", "Old summary", source, "Rule 1", 5);
    }

    @Test
    void twoDistinctVerifiersAreRequiredForVerifiedFact() {
        VerifiedFact fact = buildFact();
        when(verifiedFactRepository.findById(10L)).thenReturn(Optional.of(fact));
        when(verifiedFactRepository.save(any(VerifiedFact.class))).thenAnswer(inv -> inv.getArgument(0));

        VerifiedFact afterOne = service.recordVerification(10L, "verifier_a", ReviewDecision.APPROVED);
        assertThat(afterOne.getStatus()).isEqualTo(VerifiedFactStatus.DRAFT);
        assertThat(afterOne.getVerifier1()).isEqualTo("verifier_a");
        assertThat(afterOne.getVerifier2()).isNull();

        assertThatThrownBy(() -> service.recordVerification(10L, "VERIFIER_A", ReviewDecision.APPROVED))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Same verifier");

        VerifiedFact afterTwo = service.recordVerification(10L, "verifier_b", ReviewDecision.APPROVED);
        assertThat(afterTwo.getStatus()).isEqualTo(VerifiedFactStatus.VERIFIED);
        assertThat(afterTwo.getVerifier2()).isEqualTo("verifier_b");
    }

    @Test
    void rejectionByEitherVerifierMarksFactRejected() {
        VerifiedFact fact = buildFact();
        when(verifiedFactRepository.findById(10L)).thenReturn(Optional.of(fact));
        when(verifiedFactRepository.save(any(VerifiedFact.class))).thenAnswer(inv -> inv.getArgument(0));

        service.recordVerification(10L, "verifier_a", ReviewDecision.APPROVED);
        VerifiedFact rejected = service.recordVerification(10L, "verifier_b", ReviewDecision.REJECTED);
        assertThat(rejected.getStatus()).isEqualTo(VerifiedFactStatus.REJECTED);
    }

    @Test
    void amendingRuleResetsVerifiersAndFlagsLinkedQuestionsForReverification() {
        VerifiedFact fact = buildFact();
        when(verifiedFactRepository.findById(10L)).thenReturn(Optional.of(fact));
        when(verifiedFactRepository.save(any(VerifiedFact.class))).thenAnswer(inv -> inv.getArgument(0));
        when(questionVerificationService.flagNeedsReverificationByRuleId(10L)).thenReturn(3);

        service.recordVerification(10L, "verifier_a", ReviewDecision.APPROVED);
        service.recordVerification(10L, "verifier_b", ReviewDecision.APPROVED);
        assertThat(fact.getStatus()).isEqualTo(VerifiedFactStatus.VERIFIED);

        int flagged = service.amendRule(10L, "Savings Minimum (Amended)", "Updated summary", "Rule 1(a)", 6);
        assertThat(flagged).isEqualTo(3);
        assertThat(fact.getStatus()).isEqualTo(VerifiedFactStatus.DRAFT);
        assertThat(fact.getVerifier1()).isNull();
        assertThat(fact.getVerifier2()).isNull();
        verify(questionVerificationService).flagNeedsReverificationByRuleId(10L);
    }

    @Test
    void supersedingRuleFlagsLinkedQuestionsForReverification() {
        VerifiedFact fact = buildFact();
        when(verifiedFactRepository.findById(10L)).thenReturn(Optional.of(fact));
        when(verifiedFactRepository.save(any(VerifiedFact.class))).thenAnswer(inv -> inv.getArgument(0));
        when(questionVerificationService.flagNeedsReverificationByRuleId(10L)).thenReturn(5);

        int flagged = service.supersedeRule(10L);
        assertThat(flagged).isEqualTo(5);
        assertThat(fact.getStatus()).isEqualTo(VerifiedFactStatus.SUPERSEDED);
        verify(questionVerificationService).flagNeedsReverificationByRuleId(10L);
    }
}
