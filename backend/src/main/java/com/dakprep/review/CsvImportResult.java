package com.dakprep.review;

import java.util.List;

public record CsvImportResult(
        int totalRows,
        int verifiedCount,
        int rejectedCount,
        int draftCount,
        List<String> errors
) {
}
