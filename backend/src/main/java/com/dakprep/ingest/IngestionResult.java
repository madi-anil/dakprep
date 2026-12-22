package com.dakprep.ingest;

public record IngestionResult(
        boolean skipped,
        String fileName,
        String documentTitle,
        String sha256Hash,
        Long sourceId,
        int totalPages,
        int pagesWithText,
        long totalChunks,
        String message
) {
}
