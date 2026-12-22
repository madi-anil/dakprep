package com.dakprep.draft;

import com.dakprep.embedding.VectorSearchService;
import com.dakprep.question.OptionLabel;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Validates raw LLM JSON output strictly before any DRAFT question is persisted.
 * Rejects malformed JSON, "not_found" refusals, wrong option/correct counts, blank explanations,
 * invalid URLs, hallucinated page numbers, or cross-chunk (clause, page) citation mismatches.
 */
@Component
public class McqDraftValidator {

    private final ObjectMapper objectMapper;

    public McqDraftValidator(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public GeneratedMcqPayload parseAndValidate(
            String rawModelOutput,
            List<VectorSearchService.ChunkSearchHit> retrievedChunks,
            String expectedDocumentTitle,
            String expectedOfficialUrl
    ) {
        String json = McqDraftPromptBuilder.stripCodeFences(rawModelOutput);
        if (json.isBlank()) {
            throw new IllegalStateException("Model returned empty output");
        }

        GeneratedMcqPayload payload;
        try {
            payload = objectMapper.readValue(json, GeneratedMcqPayload.class);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Malformed MCQ JSON output from model: " + ex.getOriginalMessage(), ex);
        }

        if (payload.status() != null && "not_found".equalsIgnoreCase(payload.status().trim())) {
            throw new IllegalStateException("Model returned not_found: retrieved chunks do not support this topic");
        }
        if (isBlank(payload.stem())) {
            throw new IllegalStateException("Draft MCQ rejected: missing stem");
        }
        if (payload.options() == null || payload.options().size() != 4) {
            throw new IllegalStateException("Draft MCQ rejected: must contain exactly 4 options");
        }

        Set<OptionLabel> labels = EnumSet.noneOf(OptionLabel.class);
        int correctCount = 0;
        for (GeneratedMcqPayload.GeneratedOption opt : payload.options()) {
            if (opt == null || opt.label() == null) {
                throw new IllegalStateException("Draft MCQ rejected: option missing label");
            }
            if (!labels.add(opt.label())) {
                throw new IllegalStateException("Draft MCQ rejected: duplicate option label " + opt.label());
            }
            if (isBlank(opt.text())) {
                throw new IllegalStateException("Draft MCQ rejected: option " + opt.label() + " has blank text");
            }
            if (isBlank(opt.explanation())) {
                throw new IllegalStateException("Draft MCQ rejected: option " + opt.label() + " has blank explanation");
            }
            if (opt.isCorrect()) {
                correctCount++;
            }
        }
        if (!labels.equals(EnumSet.allOf(OptionLabel.class))) {
            throw new IllegalStateException("Draft MCQ rejected: options must be labeled A, B, C, and D");
        }
        if (correctCount != 1) {
            throw new IllegalStateException("Draft MCQ rejected: must have exactly 1 correct option, found " + correctCount);
        }

        if (isBlank(payload.citationDoc()) || isBlank(payload.citationClause()) || isBlank(payload.citationUrl())) {
            throw new IllegalStateException("Draft MCQ rejected: incomplete citation metadata");
        }
        if (!payload.citationUrl().startsWith("https://") && !payload.citationUrl().startsWith("http://")) {
            throw new IllegalStateException("Draft MCQ rejected: citationUrl must be an HTTP(S) URL");
        }
        if (payload.citationPage() == null || payload.citationPage() < 1) {
            throw new IllegalStateException("Draft MCQ rejected: citationPage must be >= 1");
        }

        if (!retrievedChunks.isEmpty()) {
            Set<Integer> allowedPages = retrievedChunks.stream()
                    .map(VectorSearchService.ChunkSearchHit::pageNumber)
                    .collect(Collectors.toSet());
            if (!allowedPages.contains(payload.citationPage())) {
                throw new IllegalStateException(
                        "Draft MCQ rejected: citationPage " + payload.citationPage()
                                + " is not present in retrieved chunks " + allowedPages
                );
            }

            String normalizedClaimedClause = normalizeClause(payload.citationClause());
            boolean sameChunkMatch = retrievedChunks.stream().anyMatch(c ->
                    c.pageNumber() == payload.citationPage()
                            && normalizeClause(c.clauseRef()).equalsIgnoreCase(normalizedClaimedClause)
            );
            if (!sameChunkMatch) {
                String availablePairs = retrievedChunks.stream()
                        .map(c -> "(p." + c.pageNumber() + ", \"" + normalizeClause(c.clauseRef()) + "\")")
                        .distinct()
                        .collect(Collectors.joining(", "));
                throw new IllegalStateException(
                        "Draft MCQ rejected: citation (p." + payload.citationPage()
                                + ", \"" + normalizedClaimedClause + "\") does not match any single retrieved chunk; available pairs: ["
                                + availablePairs + "]"
                );
            }
        }
        if (expectedDocumentTitle != null && !payload.citationDoc().trim().equalsIgnoreCase(expectedDocumentTitle.trim())) {
            throw new IllegalStateException(
                    "Draft MCQ rejected: citationDoc '" + payload.citationDoc()
                            + "' does not match source document '" + expectedDocumentTitle + "'"
            );
        }
        if (expectedOfficialUrl != null && !payload.citationUrl().trim().equalsIgnoreCase(expectedOfficialUrl.trim())) {
            throw new IllegalStateException(
                    "Draft MCQ rejected: citationUrl does not match manifest official URL"
            );
        }

        return payload;
    }

    private static String normalizeClause(String value) {
        if (value == null || value.isBlank()) {
            return "UNSPECIFIED";
        }
        return value.trim().replaceAll("\\s+", " ");
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
