package com.dakprep.pyq;

import java.time.LocalDate;
import java.util.Set;

/**
 * Untrusted staging intake record for external PYQs, Circle notifications, or blog metadata.
 * External blog answer keys and coaching explanations are strictly quarantined (hash only; never vector-eligible).
 */
public record RawPyqRecord(
        String rawPyqId,
        SourceOriginType sourceOriginType,
        String sourcePortalName,
        String fetchedFromUrl,
        String resolvedOfficialUrl,
        String contentSha256,
        int examYear,
        LocalDate examDate,
        String language,
        String rawStem,
        boolean externalAnswerKeyQuarantined,
        String externalAnswerKeySha256,
        boolean externalExplanationStripped,
        boolean vectorEligible,
        String officialDocId,
        String sectionOrClause,
        Integer pageNumber,
        LocalDate ruleEffectiveDate,
        ExtractionMethod extractionMethod,
        Double ocrConfidence,
        StalenessFlag stalenessFlag,
        Set<RuleChangeTag> ruleChangeTags,
        Set<String> topicTags
) {
    public RawPyqRecord {
        ruleChangeTags = ruleChangeTags == null ? Set.of() : Set.copyOf(ruleChangeTags);
        topicTags = topicTags == null ? Set.of() : Set.copyOf(topicTags);
    }
}
