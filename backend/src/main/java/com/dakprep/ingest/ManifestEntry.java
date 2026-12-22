package com.dakprep.ingest;

import java.time.LocalDate;

public record ManifestEntry(
        String fileName,
        String documentTitle,
        String officialUrl,
        LocalDate issueDate,
        String docVersion,
        String sha256Hash,
        String textCopyTestPassed,
        String notes
) {
}
