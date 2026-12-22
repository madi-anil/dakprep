package com.dakprep.fact;

import com.dakprep.question.QuestionVerificationService;
import com.dakprep.question.ReviewDecision;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class VerifiedFactService {

    private final VerifiedFactRepository verifiedFactRepository;
    private final QuestionVerificationService questionVerificationService;

    public VerifiedFactService(
            VerifiedFactRepository verifiedFactRepository,
            QuestionVerificationService questionVerificationService
    ) {
        this.verifiedFactRepository = verifiedFactRepository;
        this.questionVerificationService = questionVerificationService;
    }

    @Transactional
    public VerifiedFact recordVerification(Long factId, String verifierId, ReviewDecision decision) {
        if (decision == null) {
            throw new IllegalArgumentException("decision must not be null");
        }
        VerifiedFact fact = verifiedFactRepository.findById(factId)
                .orElseThrow(() -> new IllegalArgumentException("VerifiedFact not found: " + factId));

        if (decision == ReviewDecision.REJECTED) {
            fact.recordRejection(verifierId);
        } else {
            fact.recordApproval(verifierId);
        }
        return verifiedFactRepository.save(fact);
    }

    /**
     * Amending a rule clears its previous verifications (requires 2 distinct verifiers again)
     * and flags every linked question as NEEDS_REVERIFICATION.
     */
    @Transactional
    public int amendRule(Long factId, String newTitle, String newSummary, String newClauseRef, int newPageNumber) {
        VerifiedFact fact = verifiedFactRepository.findById(factId)
                .orElseThrow(() -> new IllegalArgumentException("VerifiedFact not found: " + factId));

        fact.applyAmendment(newTitle, newSummary, newClauseRef, newPageNumber);
        verifiedFactRepository.save(fact);
        return questionVerificationService.flagNeedsReverificationByRuleId(factId);
    }

    /**
     * Superseding a rule marks it SUPERSEDED and flags every linked question as NEEDS_REVERIFICATION.
     */
    @Transactional
    public int supersedeRule(Long factId) {
        VerifiedFact fact = verifiedFactRepository.findById(factId)
                .orElseThrow(() -> new IllegalArgumentException("VerifiedFact not found: " + factId));

        fact.markSuperseded();
        verifiedFactRepository.save(fact);
        return questionVerificationService.flagNeedsReverificationByRuleId(factId);
    }
}
