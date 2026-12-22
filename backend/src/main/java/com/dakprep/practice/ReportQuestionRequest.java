package com.dakprep.practice;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

public record ReportQuestionRequest(
        @NotBlank(message = "reporterEmail is required")
        @Email(message = "reporterEmail must be a valid email address")
        String reporterEmail,
        @NotBlank(message = "reason is required")
        String reason
) {
}
