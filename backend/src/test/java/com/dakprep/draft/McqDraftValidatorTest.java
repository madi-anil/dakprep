package com.dakprep.draft;

import com.dakprep.embedding.VectorSearchService;
import com.dakprep.question.LanguageCode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.genai.types.Schema;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import org.springframework.ai.google.genai.common.GoogleGenAiThinkingLevel;
import org.springframework.ai.model.ModelOptionsUtils;
import org.springframework.ai.ollama.api.OllamaChatOptions;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class McqDraftValidatorTest {

    private static final String DOC = "POSB CBS Manual, 2026 Part-I";
    private static final String URL = "https://www.indiapost.gov.in/documents/guidelines";

    private final McqDraftValidator validator = new McqDraftValidator(new ObjectMapper());
    private final List<VectorSearchService.ChunkSearchHit> chunks = List.of(
            new VectorSearchService.ChunkSearchHit(10L, 46, 43, "Rule 12", 0.1, 0.9, "Nomination takes effect...")
    );

    @Test
    void acceptsWellFormedGroundedMcqEvenWithMarkdownJsonFence() {
        String raw = """
                ```json
                {
                  "status": "ok",
                  "stem": "When does a nomination take effect in Finacle CBS?",
                  "options": [
                    {"label": "A", "text": "Date of entry in Finacle CBS", "isCorrect": true, "explanation": "Matches CBS manual."},
                    {"label": "B", "text": "End of financial year", "isCorrect": false, "explanation": "Not stated in rule."},
                    {"label": "C", "text": "Next calendar month", "isCorrect": false, "explanation": "Not stated in rule."},
                    {"label": "D", "text": "Only after maturity", "isCorrect": false, "explanation": "Contradicts rule."}
                  ],
                  "citationChunkId": 10,
                  "citationClause": "Rule 12"
                }
                ```
                """;

        GeneratedMcqPayload parsed = validator.parseAndValidate(raw, chunks, DOC, URL);
        assertThat(parsed.options()).hasSize(4);
        assertThat(parsed.citationChunkId()).isEqualTo(10L);
        assertThat(parsed.citationPage()).isEqualTo(43);
        assertThat(parsed.citationDoc()).isEqualTo(DOC);
        assertThat(parsed.citationUrl()).isEqualTo(URL);
        assertThat(parsed.citationClause()).isEqualTo("Rule 12");
    }

    @Test
    void rejectsMalformedJsonAndNotFoundResponses() {
        assertThatThrownBy(() -> validator.parseAndValidate("{not json", chunks, DOC, URL))
                .isInstanceOf(MalformedMcqJsonException.class)
                .hasMessageContaining("Malformed MCQ JSON");

        assertThatThrownBy(() -> validator.parseAndValidate("{\"status\":\"not_found\"}", chunks, DOC, URL))
                .isInstanceOf(IllegalStateException.class)
                .isNotInstanceOf(MalformedMcqJsonException.class)
                .hasMessageContaining("not_found");
    }

    @Test
    void rejectsMissingOrUnretrievedCitationChunkIdAndMultipleCorrectOptions() {
        String missingChunkId = """
                {
                  "status": "ok",
                  "stem": "Sample?",
                  "options": [
                    {"label": "A", "text": "1", "isCorrect": true, "explanation": "e1"},
                    {"label": "B", "text": "2", "isCorrect": false, "explanation": "e2"},
                    {"label": "C", "text": "3", "isCorrect": false, "explanation": "e3"},
                    {"label": "D", "text": "4", "isCorrect": false, "explanation": "e4"}
                  ],
                  "citationClause": "Rule 12"
                }
                """;
        assertThatThrownBy(() -> validator.parseAndValidate(missingChunkId, chunks, DOC, URL))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("missing citationChunkId");

        String badChunkId = missingChunkId.replace("\"citationClause\": \"Rule 12\"",
                "\"citationChunkId\": 999, \"citationClause\": \"Rule 12\"");
        assertThatThrownBy(() -> validator.parseAndValidate(badChunkId, chunks, DOC, URL))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("citationChunkId 999");

        String twoCorrect = missingChunkId
                .replace("\"citationClause\": \"Rule 12\"", "\"citationChunkId\": 10, \"citationClause\": \"Rule 12\"")
                .replace("\"text\": \"2\", \"isCorrect\": false", "\"text\": \"2\", \"isCorrect\": true");
        assertThatThrownBy(() -> validator.parseAndValidate(twoCorrect, chunks, DOC, URL))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("exactly 1 correct option");
    }

    @Test
    void buildChatOptionsEnforcesStructuredSchemaAndCompatibleThinkingLevel() throws Exception {
        ChatOptions geminiOpts = McqDraftService.buildChatOptions("gemini");
        assertThat(geminiOpts).isInstanceOf(GoogleGenAiChatOptions.class);
        GoogleGenAiChatOptions g = (GoogleGenAiChatOptions) geminiOpts;
        assertThat(g.getMaxOutputTokens()).isGreaterThanOrEqualTo(2048);
        assertThat(g.getResponseMimeType()).isEqualTo("application/json");
        assertThat(g.getResponseSchema()).isNotBlank();
        assertThat(g.getThinkingLevel()).isEqualTo(GoogleGenAiThinkingLevel.LOW);
        assertThat(g.getTemperature()).isNull();
        assertThat(g.getTopK()).isNull();

        // Confirm Spring AI's exact ModelOptionsUtils deserialization path succeeds cleanly
        Schema parsedSchema = ModelOptionsUtils.OBJECT_MAPPER.readValue(g.getResponseSchema(), Schema.class);
        assertThat(parsedSchema.properties()).isPresent();
        assertThat(parsedSchema.properties().get()).containsKeys("status", "stem", "options", "citationChunkId", "citationClause");
        assertThat(parsedSchema.required()).isPresent();
        assertThat(parsedSchema.required().get()).containsExactlyInAnyOrder("status", "stem", "options", "citationChunkId", "citationClause");

        String sysPrompt = McqDraftPromptBuilder.buildSystemPrompt();
        assertThat(sysPrompt).contains("header `clause=` heading");
        assertThat(sysPrompt).contains("trailing overlap");

        ChatOptions ollamaOpts = McqDraftService.buildChatOptions("ollama");
        assertThat(ollamaOpts).isInstanceOf(OllamaChatOptions.class);
        OllamaChatOptions o = (OllamaChatOptions) ollamaOpts;
        assertThat(o.getNumPredict()).isGreaterThanOrEqualTo(2048);
        assertThat(o.getTemperature()).isEqualTo(0.2);
        assertThat(o.getFormat()).isEqualTo("json");

        ChatOptions fallbackOpts = McqDraftService.buildChatOptions("other");
        assertThat(fallbackOpts.getMaxTokens()).isGreaterThanOrEqualTo(2048);
        assertThat(fallbackOpts.getTemperature()).isEqualTo(0.2);
    }

    @Test
    void rejectsTruncatedMidStringJsonAndAcceptsBilingualHindiJson() {
        String truncatedDry05Style = """
                {"status":"ok","stem":"Minimum deposit in KVP?","options":[{"label":"A","text":"Rs. 1000","isCorrect":true,"explanation":"Per SB Order 13/2019, minimum is Rs. 1000 and no max
                """;
        assertThatThrownBy(() -> validator.parseAndValidate(truncatedDry05Style, chunks, DOC, URL))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Malformed MCQ JSON");

        String hindiValid = """
                {
                  "status": "ok",
                  "stem": "फिनेकल सीबीएस में नामांकन किस तिथि से प्रभावी होता है?",
                  "options": [
                    {"label": "A", "text": "प्रविष्टि की तिथि से", "isCorrect": true, "explanation": "नियम 12(3) के अनुसार नामांकन फिनेकल सीबीएस में प्रविष्टि की तिथि से प्रभावी होता है।"},
                    {"label": "B", "text": "आवेदन जमा करने से पहले", "isCorrect": false, "explanation": "यह नियम के विरुद्ध है।"},
                    {"label": "C", "text": "वित्तीय वर्ष के अंत से", "isCorrect": false, "explanation": "नियम में ऐसा उल्लेख नहीं है।"},
                    {"label": "D", "text": "परिपक्वता के बाद", "isCorrect": false, "explanation": "यह गलत विकल्प है।"}
                  ],
                  "citationChunkId": 10,
                  "citationClause": "Rule 12"
                }
                """;
        GeneratedMcqPayload parsed = validator.parseAndValidate(hindiValid, chunks, DOC, URL);
        assertThat(parsed.options()).hasSize(4);
        assertThat(parsed.stem()).contains("फिनेकल सीबीएस");
        assertThat(parsed.citationPage()).isEqualTo(43);
        assertThat(parsed.citationDoc()).isEqualTo(DOC);
    }

    @Test
    void resolvesServerSidePageTitleAndUrlEvenIfLlmSuppliesWrongValues() {
        List<VectorSearchService.ChunkSearchHit> kvpChunks = List.of(
                new VectorSearchService.ChunkSearchHit(273L, 272, 259, "153. Salient Features", 0.12, 0.88,
                        "Kisan Vikas Patras salient features..."),
                new VectorSearchService.ChunkSearchHit(274L, 273, 260, "155. Deposits", 0.08, 0.92,
                        "Minimum deposit in KVP scheme is Rs. 1000/- and no maximum limit is fixed.")
        );

        String wrongLlmMetadata = """
                {
                  "status": "ok",
                  "stem": "What is the minimum deposit in KVP after SB Order 13/2019?",
                  "options": [
                    {"label": "A", "text": "Rs. 500", "isCorrect": false, "explanation": "Not stated in rule."},
                    {"label": "B", "text": "Rs. 1000", "isCorrect": true, "explanation": "Minimum deposit is Rs. 1000."},
                    {"label": "C", "text": "Rs. 5000", "isCorrect": false, "explanation": "Not stated in rule."},
                    {"label": "D", "text": "Rs. 10000", "isCorrect": false, "explanation": "Not stated in rule."}
                  ],
                  "citationChunkId": 274,
                  "citationDoc": "Wrong Manual Title",
                  "citationClause": "155. Deposits",
                  "citationPage": 259,
                  "citationUrl": "https://example.invalid/wrong"
                }
                """;

        GeneratedMcqPayload parsed = validator.parseAndValidate(wrongLlmMetadata, kvpChunks, DOC, URL);
        assertThat(parsed.citationChunkId()).isEqualTo(274L);
        assertThat(parsed.citationPage()).isEqualTo(260);
        assertThat(parsed.citationDoc()).isEqualTo(DOC);
        assertThat(parsed.citationUrl()).isEqualTo(URL);
        assertThat(parsed.citationClause()).isEqualTo("155. Deposits");
    }

    @Test
    void preservesInChunkRuleHeadingAndFallsBackWhenClauseIsAbsentFromChunk() {
        List<VectorSearchService.ChunkSearchHit> multiRuleChunks = List.of(
                new VectorSearchService.ChunkSearchHit(96L, 95, 87, "45. Issue of Interest Certificate", 0.05, 0.95,
                        "Consolidated Interest Certificate... 46. TDS Deductions under Section 194N. Form 15G/15H and PAN verification.")
        );

        String inChunkRule = """
                {
                  "status": "ok",
                  "stem": "Which form relates to Section 194N TDS deduction updates?",
                  "options": [
                    {"label": "A", "text": "Form 15G/15H", "isCorrect": true, "explanation": "Explicitly stated under rule 46."},
                    {"label": "B", "text": "Form SB-7", "isCorrect": false, "explanation": "Not stated here."},
                    {"label": "C", "text": "Form SB-26", "isCorrect": false, "explanation": "Not stated here."},
                    {"label": "D", "text": "Form NC-51", "isCorrect": false, "explanation": "Not stated here."}
                  ],
                  "citationChunkId": 96,
                  "citationClause": "  46.   TDS Deductions under Section 194N  "
                }
                """;
        GeneratedMcqPayload kept = validator.parseAndValidate(inChunkRule, multiRuleChunks, DOC, URL);
        assertThat(kept.citationPage()).isEqualTo(87);
        assertThat(kept.citationClause()).isEqualTo("46. TDS Deductions under Section 194N");

        String hallucinatedClause = inChunkRule.replace(
                "  46.   TDS Deductions under Section 194N  ",
                "999. Nonexistent Rule Heading"
        );
        GeneratedMcqPayload fellBack = validator.parseAndValidate(hallucinatedClause, multiRuleChunks, DOC, URL);
        assertThat(fellBack.citationClause()).isEqualTo("45. Issue of Interest Certificate");

        List<VectorSearchService.ChunkSearchHit> noClauseChunks = List.of(
                new VectorSearchService.ChunkSearchHit(7L, 6, 9, null, 0.2, 0.8, "General introductory text.")
        );
        String missingChunkClause = inChunkRule
                .replace("\"citationChunkId\": 96", "\"citationChunkId\": 7")
                .replace("  46.   TDS Deductions under Section 194N  ", "999. Nonexistent Rule Heading");
        GeneratedMcqPayload unspecified = validator.parseAndValidate(missingChunkClause, noClauseChunks, DOC, URL);
        assertThat(unspecified.citationPage()).isEqualTo(9);
        assertThat(unspecified.citationClause()).isEqualTo("UNSPECIFIED");
    }

    @Test
    void enforcesHttpsGovInAndNicInAllowlistOnOfficialUrl() {
        String validJson = """
                {
                  "status": "ok",
                  "stem": "When does a nomination take effect in Finacle CBS?",
                  "options": [
                    {"label": "A", "text": "Date of entry", "isCorrect": true, "explanation": "Matches CBS manual."},
                    {"label": "B", "text": "End of FY", "isCorrect": false, "explanation": "Not stated."},
                    {"label": "C", "text": "Next month", "isCorrect": false, "explanation": "Not stated."},
                    {"label": "D", "text": "After maturity", "isCorrect": false, "explanation": "Contradicts rule."}
                  ],
                  "citationChunkId": 10,
                  "citationClause": "Rule 12"
                }
                """;

        assertThat(McqDraftValidator.isAllowedOfficialUrl("https://gov.in/doc.pdf")).isTrue();
        assertThat(McqDraftValidator.isAllowedOfficialUrl("https://nic.in/doc.pdf")).isTrue();
        assertThat(McqDraftValidator.isAllowedOfficialUrl("https://www.indiapost.gov.in/documents/guidelines")).isTrue();
        assertThat(McqDraftValidator.isAllowedOfficialUrl("https://utilities.cept.gov.in/dop/pdfbind.ashx?id=15533")).isTrue();
        assertThat(McqDraftValidator.isAllowedOfficialUrl("https://egazette.gov.in/WriteReadData/2024/1.pdf")).isTrue();

        List<String> rejectedUrls = List.of(
                "http://www.indiapost.gov.in/documents/guidelines",
                "https://indiapost.gov.in.evil.com/doc.pdf",
                "https://notgov.in/doc.pdf",
                "https://indiapost.gov.in@evil.com/doc.pdf",
                "https://127.0.0.1/doc.pdf",
                "https://sapost.blogspot.com/2024/post.html",
                "https://potoolsblog.in/circular.pdf",
                "https://.gov.in/doc.pdf"
        );

        for (String badUrl : rejectedUrls) {
            assertThat(McqDraftValidator.isAllowedOfficialUrl(badUrl))
                    .as("Expected URL to be rejected: %s", badUrl)
                    .isFalse();
            assertThatThrownBy(() -> validator.parseAndValidate(validJson, chunks, DOC, badUrl))
                    .as("Validator must reject URL: %s", badUrl)
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining(".gov.in or .nic.in");
        }
    }

    @Test
    void rejectsStrayCjkHangulAndCyrillicCharactersInEnAndHiDrafts() {
        String hangulLeakInHindiStem = """
                {
                  "status": "ok",
                  "stem": "POSB CBS मैनु얼 के अनुसार, साइलेंट खाते को कैसे पुनर्जीवित किया जाता है?",
                  "options": [
                    {"label": "A", "text": "केवल HO में", "isCorrect": true, "explanation": "नियम 63(1) के अनुसार सही।"},
                    {"label": "B", "text": "केवल BO में", "isCorrect": false, "explanation": "यह गलत है।"},
                    {"label": "C", "text": "केवल ATM से", "isCorrect": false, "explanation": "यह गलत है।"},
                    {"label": "D", "text": "कहीं से नहीं", "isCorrect": false, "explanation": "यह गलत है।"}
                  ],
                  "citationChunkId": 10,
                  "citationClause": "Rule 12"
                }
                """;
        assertThatThrownBy(() -> validator.parseAndValidate(hangulLeakInHindiStem, chunks, DOC, URL, LanguageCode.HI))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("HANGUL")
                .hasMessageContaining("U+C5BC")
                .hasMessageContaining("stem");

        String fixedHindi = hangulLeakInHindiStem.replace("मैनु얼", "मैनुअल");
        GeneratedMcqPayload acceptedHi = validator.parseAndValidate(fixedHindi, chunks, DOC, URL, LanguageCode.HI);
        assertThat(acceptedHi.stem()).contains("मैनुअल");

        String cjkLeakInEnOption = """
                {
                  "status": "ok",
                  "stem": "When does a nomination take effect?",
                  "options": [
                    {"label": "A", "text": "Date of entry 邮", "isCorrect": true, "explanation": "Matches CBS manual."},
                    {"label": "B", "text": "End of FY", "isCorrect": false, "explanation": "Not stated."},
                    {"label": "C", "text": "Next month", "isCorrect": false, "explanation": "Not stated."},
                    {"label": "D", "text": "After maturity", "isCorrect": false, "explanation": "Contradicts rule."}
                  ],
                  "citationChunkId": 10,
                  "citationClause": "Rule 12"
                }
                """;
        assertThatThrownBy(() -> validator.parseAndValidate(cjkLeakInEnOption, chunks, DOC, URL, LanguageCode.EN))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("HAN")
                .hasMessageContaining("option A text");

        String cyrillicLeakInEnExplanation = cjkLeakInEnOption
                .replace("Date of entry 邮", "Date of entry")
                .replace("Not stated.", "Not st\u0430ted.");
        assertThatThrownBy(() -> validator.parseAndValidate(cyrillicLeakInEnExplanation, chunks, DOC, URL, LanguageCode.EN))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("CYRILLIC")
                .hasMessageContaining("U+0430")
                .hasMessageContaining("option B explanation");

        String kanaLeakInHiOption = fixedHindi.replace("केवल BO में", "केवल BO あ में");
        assertThatThrownBy(() -> validator.parseAndValidate(kanaLeakInHiOption, chunks, DOC, URL, LanguageCode.HI))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("HIRAGANA")
                .hasMessageContaining("option B text");

        String cleanEn = cjkLeakInEnOption.replace("Date of entry 邮", "Date of entry");
        assertThat(validator.parseAndValidate(cleanEn, chunks, DOC, URL, LanguageCode.EN).options()).hasSize(4);
    }
}
