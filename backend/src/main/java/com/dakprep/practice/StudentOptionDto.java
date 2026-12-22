package com.dakprep.practice;

import com.dakprep.question.OptionLabel;

public record StudentOptionDto(
        OptionLabel label,
        String text,
        String explanation
) {
}
