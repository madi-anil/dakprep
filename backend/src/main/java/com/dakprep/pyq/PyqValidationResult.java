package com.dakprep.pyq;

import java.util.List;
import java.util.Set;

/**
 * Immutable validation outcome returned by {@link PyqIngestionPolicyValidator}.
 */
public record PyqValidationResult(
        boolean eligible,
        CheckerStatus resultingStatus,
        StalenessFlag effectiveStalenessFlag,
        Set<RuleChangeTag> detectedRuleChangeTags,
        List<RejectionCode> rejectionCodes,
        List<String> reasons
) {
    public PyqValidationResult {
        detectedRuleChangeTags = detectedRuleChangeTags == null ? Set.of() : Set.copyOf(detectedRuleChangeTags);
        rejectionCodes = rejectionCodes == null ? List.of() : List.copyOf(rejectionCodes);
        reasons = reasons == null ? List.of() : List.copyOf(reasons);
    }
}
