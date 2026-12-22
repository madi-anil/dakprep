package com.dakprep.review;

import com.dakprep.question.ExamTrack;
import com.dakprep.question.OptionApprovalStatus;
import com.dakprep.question.OptionLabel;
import com.dakprep.question.Question;
import com.dakprep.question.QuestionOption;
import com.dakprep.question.QuestionRepository;
import com.dakprep.question.QuestionStatus;
import com.dakprep.question.QuestionVerificationService;
import com.dakprep.question.ReviewDecision;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Exports and imports the Google Sheets 2-checker review CSV matching docs/checker_review_template.csv.
 * Always writes UTF-8 with BOM so Hindi (Devanagari) renders cleanly in Google Sheets and Excel.
 */
@Service
public class CheckerCsvService {

    public static final String UTF8_BOM = "\uFEFF";

    public static final List<String> TEMPLATE_HEADERS = List.of(
            "question_id",
            "rule_id",
            "exam_track",
            "language",
            "difficulty_level",
            "stem",
            "option_a", "reason_a", "citation_a",
            "option_b", "reason_b", "citation_b",
            "option_c", "reason_c", "citation_c",
            "option_d", "reason_d", "citation_d",
            "correct_option",
            "retrieved_chunk_ids",
            "model_name",
            "model_version",
            "prompt_version",
            "checker_1_name", "checker_1_quoted_clause", "checker_1_verdict",
            "checker_2_name", "checker_2_quoted_clause", "checker_2_verdict",
            "rejected_option_letters",
            "rejection_notes"
    );

    private final QuestionRepository questionRepository;
    private final QuestionVerificationService verificationService;

    public CheckerCsvService(
            QuestionRepository questionRepository,
            QuestionVerificationService verificationService
    ) {
        this.questionRepository = questionRepository;
        this.verificationService = verificationService;
    }

    @Transactional(readOnly = true)
    public String exportDraftsCsv(QuestionStatus statusFilter) {
        List<Question> questions = statusFilter == null
                ? questionRepository.findAll()
                : questionRepository.findByStatus(statusFilter);
        return exportCsv(questions, Map.of(), "", "", "");
    }

    public String exportCsv(
            List<Question> questions,
            Map<Long, List<Long>> chunkIdsByQuestion,
            String modelName,
            String modelVersion,
            String promptVersion
    ) {
        StringBuilder sb = new StringBuilder();
        sb.append(UTF8_BOM);
        sb.append(String.join(",", TEMPLATE_HEADERS)).append("\r\n");

        for (Question q : questions) {
            Map<OptionLabel, QuestionOption> optionMap = new EnumMap<>(OptionLabel.class);
            OptionLabel correct = null;
            for (QuestionOption opt : q.getOptions().stream().sorted(Comparator.comparing(QuestionOption::getOptionLabel)).toList()) {
                optionMap.put(opt.getOptionLabel(), opt);
                if (opt.isCorrect()) {
                    correct = opt.getOptionLabel();
                }
            }

            String citation = q.getCitationDoc() + " | " + q.getCitationClause()
                    + " | p." + q.getCitationPage() + " | " + q.getCitationUrl();
            String tracks = q.getTracks().stream()
                    .map(ExamTrack::name)
                    .sorted()
                    .collect(Collectors.joining("|"));
            String chunkIds = chunkIdsByQuestion.getOrDefault(q.getId(), List.of()).stream()
                    .map(String::valueOf)
                    .collect(Collectors.joining("|"));

            List<String> row = new ArrayList<>();
            row.add(q.getId() == null ? "" : String.valueOf(q.getId()));
            row.add(q.getRule() == null || q.getRule().getId() == null ? "" : String.valueOf(q.getRule().getId()));
            row.add(tracks);
            row.add(q.getLanguage() == null ? "" : q.getLanguage().getCode());
            row.add(String.valueOf(q.getDifficultyLevel()));
            row.add(nullSafe(q.getStem()));

            for (OptionLabel label : OptionLabel.values()) {
                QuestionOption opt = optionMap.get(label);
                row.add(opt == null ? "" : nullSafe(opt.getOptionText()));
                row.add(opt == null ? "" : nullSafe(opt.getExplanation()));
                row.add(citation);
            }

            row.add(correct == null ? "" : correct.name());
            row.add(chunkIds);
            row.add(nullSafe(modelName));
            row.add(nullSafe(modelVersion));
            row.add(nullSafe(promptVersion));
            // Empty checker columns ready for independent human review in Google Sheets
            row.add(""); row.add(""); row.add("");
            row.add(""); row.add(""); row.add("");
            row.add("");
            row.add("");

            sb.append(row.stream().map(CheckerCsvService::escapeCsv).collect(Collectors.joining(",")))
                    .append("\r\n");
        }
        return sb.toString();
    }

    @Transactional
    public CsvImportResult importCsv(String rawCsv) {
        if (rawCsv == null || rawCsv.isBlank()) {
            throw new IllegalArgumentException("CSV content must not be empty");
        }
        String normalized = rawCsv.startsWith(UTF8_BOM) ? rawCsv.substring(1) : rawCsv;
        List<List<String>> rows = parseRfc4180(normalized);
        if (rows.isEmpty()) {
            throw new IllegalArgumentException("CSV header row is missing");
        }

        List<String> header = rows.getFirst().stream().map(h -> h.trim().toLowerCase(Locale.ROOT)).toList();
        if (!header.equals(TEMPLATE_HEADERS)) {
            throw new IllegalArgumentException("CSV headers do not match checker_review_template.csv");
        }

        Map<String, Integer> idx = new HashMap<>();
        for (int i = 0; i < header.size(); i++) {
            idx.put(header.get(i), i);
        }

        int processed = 0;
        int verifiedCount = 0;
        int rejectedCount = 0;
        int draftCount = 0;
        List<String> errors = new ArrayList<>();

        for (int r = 1; r < rows.size(); r++) {
            List<String> cols = rows.get(r);
            if (cols.stream().allMatch(String::isBlank)) {
                continue;
            }
            if (cols.size() != TEMPLATE_HEADERS.size()) {
                throw new IllegalArgumentException(
                        "Row " + (r + 1) + " has " + cols.size() + " columns; expected " + TEMPLATE_HEADERS.size()
                );
            }

            long questionId = parseQuestionId(cell(cols, idx, "question_id"), r + 1);
            Question question = questionRepository.findById(questionId)
                    .orElseThrow(() -> new IllegalArgumentException("Question not found: " + questionId));

            String c1Name = cell(cols, idx, "checker_1_name");
            String c1Clause = cell(cols, idx, "checker_1_quoted_clause");
            ReviewDecision c1Verdict = parseVerdict(cell(cols, idx, "checker_1_verdict"), r + 1, "checker_1_verdict");

            String c2Name = cell(cols, idx, "checker_2_name");
            String c2Clause = cell(cols, idx, "checker_2_quoted_clause");
            ReviewDecision c2Verdict = parseVerdict(cell(cols, idx, "checker_2_verdict"), r + 1, "checker_2_verdict");

            String rejectedLettersRaw = cell(cols, idx, "rejected_option_letters");
            String notes = cell(cols, idx, "rejection_notes");

            if (!c1Name.isEmpty() && !c2Name.isEmpty() && c1Name.equalsIgnoreCase(c2Name)) {
                throw new IllegalArgumentException(
                        "Row " + (r + 1) + ": checker_1 and checker_2 must be distinct (" + c1Name + ")"
                );
            }

            Set<OptionLabel> rejectedOptions = parseOptionLabels(rejectedLettersRaw, r + 1);
            for (QuestionOption opt : question.getOptions()) {
                if (rejectedOptions.contains(opt.getOptionLabel())) {
                    opt.updateApprovalStatus(OptionApprovalStatus.REJECTED);
                }
            }

            boolean bothApproved = c1Verdict == ReviewDecision.APPROVED
                    && c2Verdict == ReviewDecision.APPROVED
                    && !c1Name.isEmpty()
                    && !c2Name.isEmpty()
                    && !c1Clause.isEmpty()
                    && !c2Clause.isEmpty()
                    && rejectedOptions.isEmpty();

            if (bothApproved) {
                for (QuestionOption opt : question.getOptions()) {
                    opt.updateApprovalStatus(OptionApprovalStatus.APPROVED);
                }
            }
            questionRepository.save(question);

            if (c1Verdict != null) {
                if (c1Name.isEmpty()) {
                    throw new IllegalArgumentException("Row " + (r + 1) + ": checker_1_name is required when verdict is set");
                }
                question = verificationService.recordReview(questionId, c1Name, c1Verdict, c1Clause, notes);
            }
            if (c2Verdict != null) {
                if (c2Name.isEmpty()) {
                    throw new IllegalArgumentException("Row " + (r + 1) + ": checker_2_name is required when verdict is set");
                }
                question = verificationService.recordReview(questionId, c2Name, c2Verdict, c2Clause, notes);
            }

            // If option letters were rejected even without a checker verdict, still reject the question
            if (!rejectedOptions.isEmpty() && question.getStatus() != QuestionStatus.REJECTED) {
                question.updateStatus(QuestionStatus.REJECTED);
                question = questionRepository.save(question);
            }

            processed++;
            switch (question.getStatus()) {
                case VERIFIED -> verifiedCount++;
                case REJECTED -> rejectedCount++;
                default -> draftCount++;
            }
        }

        return new CsvImportResult(processed, verifiedCount, rejectedCount, draftCount, errors);
    }

    private static String cell(List<String> cols, Map<String, Integer> idx, String name) {
        return cols.get(idx.get(name)).trim();
    }

    private static long parseQuestionId(String raw, int rowNumber) {
        try {
            return Long.parseLong(raw);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Row " + rowNumber + ": invalid question_id '" + raw + "'");
        }
    }

    private static ReviewDecision parseVerdict(String raw, int rowNumber, String col) {
        if (raw.isEmpty()) {
            return null;
        }
        try {
            return ReviewDecision.valueOf(raw.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException(
                    "Row " + rowNumber + ": invalid " + col + " '" + raw + "' (expected APPROVED or REJECTED)"
            );
        }
    }

    private static Set<OptionLabel> parseOptionLabels(String raw, int rowNumber) {
        Set<OptionLabel> set = EnumSet.noneOf(OptionLabel.class);
        if (raw.isEmpty()) {
            return set;
        }
        Arrays.stream(raw.split("[,;\\s]+"))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .forEach(token -> {
                    try {
                        set.add(OptionLabel.valueOf(token.toUpperCase(Locale.ROOT)));
                    } catch (IllegalArgumentException ex) {
                        throw new IllegalArgumentException(
                                "Row " + rowNumber + ": invalid rejected_option_letters token '" + token + "'"
                        );
                    }
                });
        return set;
    }

    private static String escapeCsv(String value) {
        if (value == null) {
            return "";
        }
        boolean needsQuotes = value.contains(",") || value.contains("\"")
                || value.contains("\n") || value.contains("\r");
        if (!needsQuotes) {
            return value;
        }
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }

    private static String nullSafe(String value) {
        return value == null ? "" : value;
    }

    static List<List<String>> parseRfc4180(String input) {
        List<List<String>> rows = new ArrayList<>();
        List<String> currentRow = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean inQuotes = false;

        for (int i = 0; i < input.length(); i++) {
            char ch = input.charAt(i);
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < input.length() && input.charAt(i + 1) == '"') {
                        field.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    field.append(ch);
                }
            } else {
                if (ch == '"') {
                    inQuotes = true;
                } else if (ch == ',') {
                    currentRow.add(field.toString());
                    field.setLength(0);
                } else if (ch == '\r') {
                    if (i + 1 < input.length() && input.charAt(i + 1) == '\n') {
                        i++;
                    }
                    currentRow.add(field.toString());
                    field.setLength(0);
                    rows.add(currentRow);
                    currentRow = new ArrayList<>();
                } else if (ch == '\n') {
                    currentRow.add(field.toString());
                    field.setLength(0);
                    rows.add(currentRow);
                    currentRow = new ArrayList<>();
                } else {
                    field.append(ch);
                }
            }
        }
        if (inQuotes) {
            throw new IllegalArgumentException("Malformed CSV: unterminated quoted field");
        }
        if (!field.isEmpty() || !currentRow.isEmpty()) {
            currentRow.add(field.toString());
            rows.add(currentRow);
        }
        return rows;
    }
}
