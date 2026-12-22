package com.dakprep.practice;

/**
 * Student-facing citation DTO. Exposes metadata only — NEVER raw chunk text.
 */
public record StudentCitationDto(
        String documentTitle,
        String clauseRef,
        int pageNumber,
        String officialUrl
) {
}
