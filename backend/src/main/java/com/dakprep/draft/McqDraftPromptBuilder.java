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

    public static final String PROMPT_VERSION = "v1.3-structured-json";
    public static final double DEFAULT_TEMPERATURE = 0.2;
    public static final int DEFAULT_MAX_OUTPUT_TOKENS = 2048;
    public static final String JSON_MIME_TYPE = "application/json";
    public static final String OLLAMA_JSON_FORMAT = "json";

    /**
     * Native Gemini structured-output Schema matching {@link GeneratedMcqPayload} (deserialized
     * into {@code com.google.genai.types.Schema} by Spring AI GoogleGenAiChatModel).
     */
    public static final String GEMINI_MCQ_RESPONSE_SCHEMA = """
            {
              "type": "OBJECT",
              "properties": {
                "status": {
                  "type": "STRING",
                  "enum": ["ok", "not_found"]
                },
                "stem": {
                  "type": "STRING",
                  "nullable": true
                },
                "options": {
                  "type": "ARRAY",
                  "nullable": true,
                  "minItems": 4,
                  "maxItems": 4,
                  "items": {
                    "type": "OBJECT",
                    "properties": {
                      "label": {
                        "type": "STRING",
                        "enum": ["A", "B", "C", "D"]
                      },
                      "text": {
                        "type": "STRING"
                      },
                      "isCorrect": {
                        "type": "BOOLEAN"
                      },
                      "explanation": {
                        "type": "STRING"
                      }
                    },
                    "required": ["label", "text", "isCorrect", "explanation"],
                    "propertyOrdering": ["label", "text", "isCorrect", "explanation"]
                  }
                },
                "citationChunkId": {
                  "type": "INTEGER",
                  "nullable": true
                },
                "citationClause": {
                  "type": "STRING",
                  "nullable": true
                }
              },
              "required": ["status", "stem", "options", "citationChunkId", "citationClause"],
              "propertyOrdering": ["status", "stem", "options", "citationChunkId", "citationClause"]
            }
            """;

    private McqDraftPromptBuilder() {
    }

    public static String buildJsonRetryCorrectionPrompt() {
        return "Your previous response was not valid JSON. Return ONLY a single valid JSON object matching the required schema with no markdown, commentary, or extra brackets.";
    }

    public static String buildSystemPrompt() {
        return """
                You are drafting original multiple-choice questions for India Post LDCE exams (MTS, Postman/MG, PA/SA).
                NON-NEGOTIABLE GROUNDING RULES:
                1. Answer and cite ONLY using facts explicitly stated in the provided reference excerpts.
                2. If the provided excerpts do NOT contain enough information to answer the topic unambiguously, return:
                   {"status":"not_found","stem":null,"options":null,"citationChunkId":null,"citationClause":null}
                3. Do NOT invent rules, limits, dates, percentages, clauses, or URLs.
                4. Write original question wording and concise explanations — do NOT copy long passages verbatim.
                5. Provide EXACTLY 4 options labeled A, B, C, D with EXACTLY 1 option having "isCorrect": true.
                6. Provide a factually grounded explanation for EVERY option (both right and wrong options).
                7. Difficulty level (1=basic recall, 2=applied rule/condition, 3=multi-condition/exception) is SEPARATE from reading level (SIMPLE=short plain sentences, STANDARD=exam-standard formal, ADVANCED=concise technical/statutory phrasing).
                8. Choose ONE excerpt block as the primary citation source and return its exact integer "citationChunkId" from `chunkId=` in that excerpt's header line. When multiple excerpts overlap and both contain the supporting sentence, you MUST select the excerpt whose header `clause=` heading directly names the rule containing that sentence (i.e., the excerpt starting on that rule's own page, NOT an earlier excerpt where the sentence appears only in the trailing overlap). Also return "citationClause" as the specific rule/clause heading visible inside that exact chunk (or its header `clause=` value). Do NOT invent chunk IDs or headings. (Document title, page number, and official URL are resolved server-side from the matched chunk.)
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
                  "citationChunkId": 123,
                  "citationClause": "<specific rule/clause heading visible inside that chunk>"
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
        sb.append("REFERENCE EXCERPTS (cite the exact integer chunkId= of the excerpt whose header clause= directly names the rule proving your answer; prefer that rule's own excerpt over an earlier overlapping excerpt):\n");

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
