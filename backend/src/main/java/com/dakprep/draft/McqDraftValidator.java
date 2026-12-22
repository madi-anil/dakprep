package com.dakprep.draft;

import com.dakprep.embedding.VectorSearchService;
import com.dakprep.question.LanguageCode;
import com.dakprep.question.OptionLabel;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Validates raw LLM JSON output strictly before any DRAFT question is persisted.
 * Rejects malformed JSON, "not_found" refusals, wrong option/correct counts, blank explanations,
 * and missing or unretrieved citationChunkId values.
 * Deterministically resolves document title, page number, and official URL server-side from the
 * matched retrieved chunk and source metadata (never trusting LLM-transcribed page numbers).
 */
@Component
public class McqDraftValidator {

    private static final Pattern ALLOWED_GOV_HOST_PATTERN = Pattern.compile(
            "^([a-z0-9]([a-z0-9-]*[a-z0-9])?\\.)*(gov|nic)\\.in$"
    );

    private static final Set<Character.UnicodeScript> DISALLOWED_SCRIPTS = EnumSet.of(
            Character.UnicodeScript.HAN,
            Character.UnicodeScript.HIRAGANA,
            Character.UnicodeScript.KATAKANA,
            Character.UnicodeScript.HANGUL,
            Character.UnicodeScript.CYRILLIC
    );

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
        return parseAndValidate(rawModelOutput, retrievedChunks, expectedDocumentTitle, expectedOfficialUrl, null);
    }

    public GeneratedMcqPayload parseAndValidate(
            String rawModelOutput,
            List<VectorSearchService.ChunkSearchHit> retrievedChunks,
            String expectedDocumentTitle,
            String expectedOfficialUrl,
            LanguageCode expectedLanguage
    ) {
        String json = McqDraftPromptBuilder.stripCodeFences(rawModelOutput);
        if (json.isBlank()) {
            throw new IllegalStateException("Model returned empty output");
        }

        GeneratedMcqPayload payload;
        try {
            payload = objectMapper.readValue(json, GeneratedMcqPayload.class);
        } catch (JsonProcessingException ex) {
            throw new MalformedMcqJsonException("Malformed MCQ JSON output from model: " + ex.getOriginalMessage(), ex);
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

        if (expectedLanguage == null || expectedLanguage == LanguageCode.EN || expectedLanguage == LanguageCode.HI) {
            validateAllowedScripts(payload.stem(), "stem", expectedLanguage);
            for (GeneratedMcqPayload.GeneratedOption opt : payload.options()) {
                validateAllowedScripts(opt.text(), "option " + opt.label() + " text", expectedLanguage);
                validateAllowedScripts(opt.explanation(), "option " + opt.label() + " explanation", expectedLanguage);
            }
            validateAllowedScripts(payload.citationClause(), "citationClause", expectedLanguage);
        }

        if (payload.citationChunkId() == null) {
            throw new IllegalStateException("Draft MCQ rejected: missing citationChunkId");
        }
        if (retrievedChunks == null || retrievedChunks.isEmpty()) {
            throw new IllegalStateException("Draft MCQ rejected: no retrieved chunks available to resolve citationChunkId");
        }

        VectorSearchService.ChunkSearchHit matchedChunk = retrievedChunks.stream()
                .filter(c -> Objects.equals(c.chunkId(), payload.citationChunkId()))
                .findFirst()
                .orElseThrow(() -> {
                    List<Long> allowedIds = retrievedChunks.stream()
                            .map(VectorSearchService.ChunkSearchHit::chunkId)
                            .toList();
                    return new IllegalStateException(
                            "Draft MCQ rejected: citationChunkId " + payload.citationChunkId()
                                    + " is not present in retrieved chunks " + allowedIds
                    );
                });

        if (isBlank(expectedDocumentTitle) || isBlank(expectedOfficialUrl)) {
            throw new IllegalStateException("Draft MCQ rejected: source document metadata is incomplete");
        }
        String resolvedUrl = expectedOfficialUrl.trim();
        if (!isAllowedOfficialUrl(resolvedUrl)) {
            throw new IllegalStateException(
                    "Draft MCQ rejected: source officialUrl must be an https:// URL on a .gov.in or .nic.in domain"
            );
        }

        String resolvedDoc = expectedDocumentTitle.trim();
        int resolvedPage = matchedChunk.pageNumber();
        String resolvedClause = resolveClause(payload.citationClause(), matchedChunk);

        return new GeneratedMcqPayload(
                payload.status(),
                payload.stem(),
                payload.options(),
                matchedChunk.chunkId(),
                resolvedDoc,
                resolvedClause,
                resolvedPage,
                resolvedUrl
        );
    }

    /**
     * Validates that a URL uses HTTPS with no userinfo and targets an exact {@code gov.in}/{@code nic.in}
     * host or a proper subdomain ({@code *.gov.in}, {@code *.nic.in}). Rejects plain HTTP, spoofed suffixes
     * like {@code indiapost.gov.in.evil.com}, userinfo tricks, IP literals, and non-official blog domains.
     */
    public static boolean isAllowedOfficialUrl(String url) {
        if (url == null || url.isBlank()) {
            return false;
        }
        String trimmed = url.trim();
        URI uri;
        try {
            uri = new URI(trimmed);
        } catch (URISyntaxException ex) {
            return false;
        }
        if (uri.getScheme() == null || !"https".equalsIgnoreCase(uri.getScheme())) {
            return false;
        }
        if (uri.getRawUserInfo() != null) {
            return false;
        }
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            return false;
        }
        String normalizedHost = host.toLowerCase(Locale.ROOT);
        if (normalizedHost.endsWith(".")) {
            return false;
        }
        return ALLOWED_GOV_HOST_PATTERN.matcher(normalizedHost).matches();
    }

    private static String resolveClause(String claimedClause, VectorSearchService.ChunkSearchHit matchedChunk) {
        String fallbackClause = normalizeWhitespace(matchedChunk.clauseRef());
        if (fallbackClause.isEmpty()) {
            fallbackClause = "UNSPECIFIED";
        }
        String normalizedClaimed = normalizeWhitespace(claimedClause);
        if (normalizedClaimed.isEmpty()) {
            return fallbackClause;
        }

        String claimedLower = normalizedClaimed.toLowerCase(Locale.ROOT);
        String chunkClauseLower = fallbackClause.toLowerCase(Locale.ROOT);
        String chunkTextLower = normalizeWhitespace(matchedChunk.content()).toLowerCase(Locale.ROOT);

        if (chunkClauseLower.contains(claimedLower) || chunkTextLower.contains(claimedLower)) {
            return normalizedClaimed;
        }
        return fallbackClause;
    }

    private static String normalizeWhitespace(String value) {
        if (value == null || value.isBlank()) {
            return "";
        }
        return value.trim().replaceAll("\\s+", " ");
    }

    public static boolean containsDisallowedScript(String value) {
        return findFirstDisallowedScript(value) != null;
    }

    private static void validateAllowedScripts(String value, String fieldName, LanguageCode language) {
        if (value == null || value.isEmpty()) {
            return;
        }
        DisallowedChar leak = findFirstDisallowedScript(value);
        if (leak != null) {
            String langLabel = language == null ? "en/hi" : language.name();
            throw new IllegalStateException(String.format(
                    Locale.ROOT,
                    "Draft MCQ rejected: disallowed %s character '%s' (U+%04X) in %s for language %s",
                    leak.script().name(),
                    new String(Character.toChars(leak.codePoint())),
                    leak.codePoint(),
                    fieldName,
                    langLabel
            ));
        }
    }

    private static DisallowedChar findFirstDisallowedScript(String value) {
        if (value == null || value.isEmpty()) {
            return null;
        }
        for (int i = 0; i < value.length(); ) {
            int cp = value.codePointAt(i);
            Character.UnicodeScript script = Character.UnicodeScript.of(cp);
            if (DISALLOWED_SCRIPTS.contains(script)) {
                return new DisallowedChar(cp, script);
            }
            i += Character.charCount(cp);
        }
        return null;
    }

    private record DisallowedChar(int codePoint, Character.UnicodeScript script) {
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
