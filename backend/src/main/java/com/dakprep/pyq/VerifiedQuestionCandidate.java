package com.dakprep.pyq;

import java.time.LocalDate;
import java.util.Set;

/**
 * Candidate eligible for production verified_questions or golden evaluation sets ONLY after passing
 * {@link PyqIngestionPolicyValidator}.
 * External blog answer keys or coaching notes must NEVER enter this record.
 */
public record VerifiedQuestionCandidate(
        String officialDocId,
        String sectionOrClause,
        Integer pageNumber,
        LocalDate ruleEffectiveDate,
        Double ocrConfidence,
        CheckerStatus checkerStatus,
        SourceOriginType sourceOriginType,
        String officialSourceUrl,
        String contentSha256,
        StalenessFlag stalenessFlag,
        Set<RuleChangeTag> ruleChangeTags,
        Long citationChunkId,
        String questionText,
        String language,
        ExtractionMethod extractionMethod,
        LocalDate examDate,
        Set<String> topicTags,
        boolean externalAnswerKeyPresent,
        String externalExplanationText
) {
    public VerifiedQuestionCandidate {
        ruleChangeTags = ruleChangeTags == null ? Set.of() : Set.copyOf(ruleChangeTags);
        topicTags = topicTags == null ? Set.of() : Set.copyOf(topicTags);
    }
}
