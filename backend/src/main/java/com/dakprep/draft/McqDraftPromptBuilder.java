package com.dakprep.draft;

import com.dakprep.embedding.VectorSearchService;
import com.dakprep.question.LanguageCode;
import com.dakprep.question.ReadingLevel;

import java.util.List;

/**
 * Canonical prompt builder shared by Step 6 draft generation and Step 7 dual-model benchmark
 * so Gemini and Ollama receive byte-identical instructions, chunks, and temperature settings.
 */
public final class McqDraftPromptBuilder {

    public static final String PROMPT_VERSION = "v1.1-grounded-mcq";
    public static final double DEFAULT_TEMPERATURE = 0.2;
    public static final int DEFAULT_MAX_OUTPUT_TOKENS = 2048;
    public static final String JSON_MIME_TYPE = "application/json";
    public static final String OLLAMA_JSON_FORMAT = "json";

    private McqDraftPromptBuilder() {
    }

    public static String buildSystemPrompt() {
        return """
                You are drafting original multiple-choice questions for India Post LDCE exams (MTS, Postman/MG, PA/SA).
                NON-NEGOTIABLE GROUNDING RULES:
                1. Answer and cite ONLY using facts explicitly stated in the provided reference excerpts.
                2. If the provided excerpts do NOT contain enough information to answer the topic unambiguously, return ONLY:
                   {"status":"not_found"}
                3. Do NOT invent rules, limits, dates, percentages, clauses, or URLs.
                4. Write original question wording and concise explanations — do NOT copy long passages verbatim.
                5. Provide EXACTLY 4 options labeled A, B, C, D with EXACTLY 1 option having "isCorrect": true.
                6. Provide a factually grounded explanation for EVERY option (both right and wrong options).
                7. Difficulty level (1=basic recall, 2=applied rule/condition, 3=multi-condition/exception) is SEPARATE from reading level (SIMPLE=short plain sentences, STANDARD=exam-standard formal, ADVANCED=concise technical/statutory phrasing).
                8. Choose ONE excerpt block as the primary citation source and copy BOTH "citationPage" (from `page=`) and "citationClause" (verbatim from `clause=`) from that EXACT SAME excerpt header line. NEVER pair `page=` from one excerpt with `clause=` from another excerpt, and NEVER replace the header `clause=` string with a different heading from inside the excerpt body.
                9. Return RAW JSON ONLY (no markdown fences, no commentary) matching this exact schema:
                {
                  "status": "ok",
                  "stem": "...",
                  "options": [
                    {"label": "A", "text": "...", "isCorrect": false, "explanation": "..."},
                    {"label": "B", "text": "...", "isCorrect": true, "explanation": "..."},
                    {"label": "C", "text": "...", "isCorrect": false, "explanation": "..."},
                    {"label": "D", "text": "...", "isCorrect": false, "explanation": "..."}
                  ],
                  "citationDoc": "<exact document title from metadata>",
                  "citationClause": "<exact clause= value copied verbatim from the chosen excerpt header>",
                  "citationPage": 123,
                  "citationUrl": "<exact officialUrl from metadata>"
                }
                """;
    }

    public static String buildUserPrompt(
            String topic,
            LanguageCode language,
            int difficultyLevel,
            ReadingLevel readingLevel,
            String documentTitle,
            String officialUrl,
            List<VectorSearchService.ChunkSearchHit> chunks
    ) {
        StringBuilder sb = new StringBuilder();
        sb.append("TOPIC: ").append(topic.trim()).append('\n');
        sb.append("OUTPUT LANGUAGE: ").append(language.getCode()).append('\n');
        sb.append("DIFFICULTY LEVEL (1-3): ").append(difficultyLevel).append('\n');
        sb.append("READING LEVEL: ").append(readingLevel.name()).append('\n');
        sb.append("DOCUMENT TITLE: ").append(documentTitle).append('\n');
        sb.append("OFFICIAL URL: ").append(officialUrl).append("\n\n");
        sb.append("REFERENCE EXCERPTS (copy citationPage and citationClause verbatim from the SAME excerpt header line):\n");

        for (int i = 0; i < chunks.size(); i++) {
            VectorSearchService.ChunkSearchHit c = chunks.get(i);
            sb.append("--- EXCERPT ").append(i + 1)
                    .append(" | chunkId=").append(c.chunkId())
                    .append(" | page=").append(c.pageNumber())
                    .append(" | clause=").append(c.clauseRef() == null ? "UNSPECIFIED" : c.clauseRef())
                    .append(" ---\n");
            sb.append(c.content()).append("\n\n");
        }
        return sb.toString();
    }

    public static String stripCodeFences(String rawResponse) {
        if (rawResponse == null) {
            return "";
        }
        String trimmed = rawResponse.trim();
        if (trimmed.startsWith("```")) {
            int firstNewline = trimmed.indexOf('\n');
            if (firstNewline >= 0) {
                trimmed = trimmed.substring(firstNewline + 1);
            }
            if (trimmed.endsWith("```")) {
                trimmed = trimmed.substring(0, trimmed.length() - 3);
            }
        }
        return trimmed.trim();
    }
}
