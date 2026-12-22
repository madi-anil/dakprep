package com.dakprep.ingest;

import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Splits page-extracted PDF text into sentence-aware overlapping chunks (~600-900 tokens)
 * while preserving the starting page_number and the latest detected clause_ref heading.
 */
@Component
public class PdfTextChunker {

    // Conservative approximations for English/mixed India Post manuals (~4 chars/token)
    public static final int DEFAULT_TARGET_CHARS = 2800; // ~700 tokens
    public static final int DEFAULT_MAX_CHARS = 3400;    // ~850 tokens
    public static final int DEFAULT_OVERLAP_CHARS = 450; // ~110 tokens

    private static final Pattern GAZETTE_HEADER_PATTERN = Pattern.compile(
            "^(?:"
                    + "\\[?\\s*(?:PART|भाग)\\s+[IVXLCDM0-9]+\\s*[—–\\-]+\\s*(?:SEC(?:TION)?\\.?|खण्\\s*ड)\\b"
                    + "|(?:\\d+\\s+)?THE\\s+GAZETTE\\s+OF\\s+INDIA\\b"
                    + "|SEC(?:TION)?\\.?\\s*\\d+\\s*\\]\\s*THE\\s+GAZETTE\\s+OF\\s+INDIA\\b"
                    + "|.*\\[\\s*PART\\s+[IVXLCDM0-9]+\\s*[—–\\-]+.*"
                    + "|\\d+\\s*\\]\\s*THE\\s+GAZETTE\\s+OF\\s+INDIA\\b"
                    + ")",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
    );

    private static final Pattern CLAUSE_HEADING_PATTERN = Pattern.compile(
            "^(?:"
                    + "(?:CHAPTER|Chapter|PART|Part|SECTION|Section|ANNEXURE|Annexure|APPENDIX|Appendix|SCHEDULE|Schedule)\\s+[IVXLCDM0-9]+(?:[.\\-][0-9A-Za-z]+)*\\b"
                    + "|(?:TABLE|Table)\\s+[IVXLCDM0-9]+(?:\\s+[A-Z])?\\b"
                    + "|(?:Rule|RULE|Regulation|REGULATION|Clause|CLAUSE|Para|PARA)\\s+\\d+[A-Z]?(?:\\.\\d+)*(?:\\([a-zA-Z0-9]+\\))*"
                    + "|SB\\s+Order\\s+(?:No\\.\\s*)?\\d+/\\d{4}"
                    + ")"
    );

    private static final Pattern NUMBERED_HEADING_PATTERN = Pattern.compile(
            "^(\\d{1,3}[A-Z]?\\.\\s+[A-Z][A-Za-z0-9 &()'’/\\-]{2,60})$"
    );

    private static final Pattern PROSE_VERB_PATTERN = Pattern.compile(
            "\\b(?:shall|must|should|will|would|may|can|cannot|could|is|are|was|were|has|have|had|been|being|if|where|when|who|which|that|there|hereby|standing|exceeding|received|provided|does|did|do)\\b",
            Pattern.CASE_INSENSITIVE
    );

    public record PageText(int pageNumber, String text) {
    }

    public record ChunkDraft(int chunkIndex, int pageNumber, String clauseRef, String content, String chunkHash) {
    }

    public List<ChunkDraft> chunk(List<PageText> pages) {
        return chunk(pages, DEFAULT_TARGET_CHARS, DEFAULT_MAX_CHARS, DEFAULT_OVERLAP_CHARS);
    }

    public List<ChunkDraft> chunk(List<PageText> pages, int targetChars, int maxChars, int overlapChars) {
        if (targetChars <= 0 || maxChars < targetChars || overlapChars < 0 || overlapChars >= targetChars) {
            throw new IllegalArgumentException("Invalid chunking parameters");
        }

        List<Segment> segments = new ArrayList<>();
        String currentClause = null;

        for (PageText page : pages) {
            String normalized = normalizeText(page.text());
            if (normalized.isEmpty()) {
                continue;
            }
            for (String rawLine : normalized.split("\n")) {
                String line = rawLine.trim();
                if (line.isEmpty()) {
                    continue;
                }
                String detected = detectClauseRef(line);
                if (detected != null) {
                    currentClause = detected;
                }
                for (String sentence : splitIntoSentences(line, maxChars)) {
                    segments.add(new Segment(page.pageNumber(), currentClause, sentence));
                }
            }
        }

        List<ChunkDraft> drafts = new ArrayList<>();
        int start = 0;
        int chunkIndex = 0;

        while (start < segments.size()) {
            StringBuilder buffer = new StringBuilder();
            int end = start;
            int firstPage = segments.get(start).pageNumber();
            String chunkClause = segments.get(start).clauseRef();

            while (end < segments.size()) {
                String piece = segments.get(end).text();
                int addedLen = buffer.isEmpty() ? piece.length() : buffer.length() + 1 + piece.length();
                if (!buffer.isEmpty() && addedLen > targetChars) {
                    if (buffer.length() < (int) (targetChars * 0.6) && addedLen <= maxChars) {
                        buffer.append(' ').append(piece);
                        if (chunkClause == null && segments.get(end).clauseRef() != null) {
                            chunkClause = segments.get(end).clauseRef();
                        }
                        end++;
                    }
                    break;
                }
                if (!buffer.isEmpty()) {
                    buffer.append(' ');
                }
                buffer.append(piece);
                if (chunkClause == null && segments.get(end).clauseRef() != null) {
                    chunkClause = segments.get(end).clauseRef();
                }
                end++;
            }

            String content = buffer.toString().trim();
            if (!content.isEmpty()) {
                drafts.add(new ChunkDraft(
                        chunkIndex++,
                        firstPage,
                        chunkClause,
                        content,
                        sha256Hex(content)
                ));
            }

            if (end >= segments.size()) {
                break;
            }

            // Walk backward to build sentence-aligned overlap
            int nextStart = end;
            int overlapSoFar = 0;
            while (nextStart > start + 1 && overlapSoFar < overlapChars) {
                nextStart--;
                overlapSoFar += segments.get(nextStart).text().length() + 1;
            }
            if (nextStart <= start) {
                nextStart = end;
            }
            start = nextStart;
        }

        return drafts;
    }

    static String detectClauseRef(String line) {
        if (line == null) {
            return null;
        }
        String trimmed = line.trim().replaceAll("\\s+", " ");
        if (trimmed.isEmpty() || trimmed.length() > 85) {
            return null;
        }
        if (trimmed.endsWith(",") || trimmed.endsWith(";") || trimmed.endsWith(":")) {
            return null;
        }
        // Ignore Table of Contents dot-leader lines
        if (trimmed.contains("....")) {
            return null;
        }
        // Ignore Gazette of India mastheads and running page headers (e.g., "PART II — Section 1", "PART II—SEC. 3(ii)")
        if (GAZETTE_HEADER_PATTERN.matcher(trimmed).find()) {
            return null;
        }
        Matcher structural = CLAUSE_HEADING_PATTERN.matcher(trimmed);
        if (structural.find()) {
            String matched = structural.group(0).trim().replaceAll("\\s+", " ");
            return matched.length() > 80 ? matched.substring(0, 80).trim() : matched;
        }
        // Strict numbered manual heading (e.g., "12. NOMINATION", "46. TDS Deductions under Section 194N")
        if (!trimmed.endsWith(".") && !trimmed.contains("Rs.") && trimmed.length() <= 75) {
            Matcher numbered = NUMBERED_HEADING_PATTERN.matcher(trimmed);
            if (numbered.matches() && !PROSE_VERB_PATTERN.matcher(trimmed).find()) {
                return numbered.group(1).trim();
            }
        }
        return null;
    }

    private static String normalizeText(String text) {
        if (text == null || text.isBlank()) {
            return "";
        }
        return text
                .replace("\u0000", "")
                .replace("\r\n", "\n")
                .replace('\r', '\n')
                .replace('\u00A0', ' ')
                .replaceAll("[\\t ]+", " ")
                .trim();
    }

    private static List<String> splitIntoSentences(String text, int maxChars) {
        List<String> result = new ArrayList<>();
        // Split cleanly after '.', '?', '!', or Devanagari danda '।' followed by whitespace
        String[] parts = text.split("(?<=[.?!।])\\s+");
        for (String part : parts) {
            String trimmed = part.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            if (trimmed.length() <= maxChars) {
                result.add(trimmed);
            } else {
                // Fallback word-boundary split for abnormally long lines without punctuation
                int pos = 0;
                while (pos < trimmed.length()) {
                    int limit = Math.min(pos + maxChars, trimmed.length());
                    if (limit < trimmed.length()) {
                        int lastSpace = trimmed.lastIndexOf(' ', limit);
                        if (lastSpace > pos) {
                            limit = lastSpace;
                        }
                    }
                    String slice = trimmed.substring(pos, limit).trim();
                    if (!slice.isEmpty()) {
                        result.add(slice);
                    }
                    pos = limit;
                    while (pos < trimmed.length() && trimmed.charAt(pos) == ' ') {
                        pos++;
                    }
                }
            }
        }
        return result;
    }

    public static String sha256Hex(String text) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(text.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest).toUpperCase(Locale.ROOT);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm unavailable", e);
        }
    }

    private record Segment(int pageNumber, String clauseRef, String text) {
    }
}
