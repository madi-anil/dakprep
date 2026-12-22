package com.dakprep.draft;

import com.dakprep.question.OptionLabel;

import java.util.List;

public record GeneratedMcqPayload(
        String status,
        String stem,
        List<GeneratedOption> options,
        String citationDoc,
        String citationClause,
        Integer citationPage,
        String citationUrl
) {
    public record GeneratedOption(
            OptionLabel label,
            String text,
            boolean isCorrect,
            String explanation
    ) {
    }
}
