package com.dakprep.practice;

import com.dakprep.question.ReportStatus;

import java.time.Instant;

public record ReportQuestionResponse(
        Long reportId,
        Long questionId,
        ReportStatus status,
        Instant createdAt
) {
}
