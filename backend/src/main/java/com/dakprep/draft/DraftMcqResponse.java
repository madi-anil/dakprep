package com.dakprep.draft;

import com.dakprep.question.ExamTrack;
import com.dakprep.question.OptionLabel;
import com.dakprep.question.QuestionStatus;
import com.dakprep.question.ReadingLevel;

import java.util.List;
import java.util.Set;

/**
 * Internal draft response DTO for reviewers/devs (NOT student-facing).
 * Intentionally omits raw chunk text; records retrievedChunkIds only for auditability.
 */
public record DraftMcqResponse(
        Long questionId,
        Long ruleId,
        QuestionStatus status,
        Set<ExamTrack> tracks,
        String circle,
        String language,
        int difficultyLevel,
        ReadingLevel readingLevel,
        String stem,
        List<DraftOptionDto> options,
        String citationDoc,
        String citationClause,
        int citationPage,
        String citationUrl,
        List<Long> retrievedChunkIds,
        String modelProvider,
        String promptVersion
) {
    public record DraftOptionDto(
            OptionLabel label,
            String text,
            boolean isCorrect,
            String explanation
    ) {
    }
}
