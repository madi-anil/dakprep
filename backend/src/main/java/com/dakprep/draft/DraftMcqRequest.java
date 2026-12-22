package com.dakprep.draft;

import com.dakprep.question.ExamTrack;
import com.dakprep.question.LanguageCode;
import com.dakprep.question.ReadingLevel;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.Set;

public record DraftMcqRequest(
        @NotBlank(message = "topic is required")
        String topic,
        @NotEmpty(message = "at least one exam track is required")
        Set<ExamTrack> tracks,
        String circle,
        @NotNull(message = "language is required")
        LanguageCode language,
        @Min(value = 1, message = "difficultyLevel must be between 1 and 3")
        @Max(value = 3, message = "difficultyLevel must be between 1 and 3")
        int difficultyLevel,
        @NotNull(message = "readingLevel is required")
        ReadingLevel readingLevel,
        Long ruleId,
        @Min(1)
        @Max(10)
        Integer topK,
        String sourceFileName
) {
    public DraftMcqRequest(
            String topic,
            Set<ExamTrack> tracks,
            String circle,
            LanguageCode language,
            int difficultyLevel,
            ReadingLevel readingLevel,
            Long ruleId,
            Integer topK
    ) {
        this(topic, tracks, circle, language, difficultyLevel, readingLevel, ruleId, topK, null);
    }

    public int resolvedTopK() {
        return topK == null ? 5 : topK;
    }

    public String resolvedSourceFileName(String defaultFileName) {
        return (sourceFileName == null || sourceFileName.isBlank()) ? defaultFileName : sourceFileName.trim();
    }
}
