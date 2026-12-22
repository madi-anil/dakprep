package com.dakprep.practice;

import com.dakprep.question.ExamTrack;
import com.dakprep.question.OptionLabel;
import com.dakprep.question.ReadingLevel;

import java.util.List;
import java.util.Set;

/**
 * Student-facing question response DTO.
 * Zero chunk text, chunk IDs, or internal checker metadata are ever included here.
 */
public record StudentQuestionDto(
        Long id,
        Set<ExamTrack> tracks,
        String circle,
        String language,
        int difficultyLevel,
        ReadingLevel readingLevel,
        String stem,
        OptionLabel correctOption,
        List<StudentOptionDto> options,
        StudentCitationDto citation
) {
}
