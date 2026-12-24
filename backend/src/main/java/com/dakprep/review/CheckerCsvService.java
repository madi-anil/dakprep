package com.dakprep.review;

import com.dakprep.pyq.PyqValidationResult;
import com.dakprep.question.ExamTrack;
import com.dakprep.question.OptionApprovalStatus;
import com.dakprep.question.OptionLabel;
import com.dakprep.question.Question;
import com.dakprep.question.QuestionOption;
import com.dakprep.question.QuestionRepository;
import com.dakprep.question.QuestionReview;
import com.dakprep.question.QuestionStatus;
import com.dakprep.question.QuestionVerificationService;
import com.dakprep.question.ReviewDecision;
import com.dakprep.source.DocumentChunk;
import com.dakprep.source.DocumentChunkRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Exports and imports the Google Sheets 2-checker review CSV matching docs/checker_review_template.csv.
 * Always writes UTF-8 with BOM so Hindi (Devanagari) renders cleanly in Google Sheets and Excel.
 * Neutralizes spreadsheet formula injection on export and never bulk-approves unreviewed options on import.
 */
@Service
public class CheckerCsvService {

    public static final String UTF8_BOM = "\uFEFF";

    private static final Pattern EMBEDDED_FORMULA_PATTERN =
            Pattern.compile("(\\r?\\n|\\r)([ \\t\\f\\x0B]*[=+\\-@])");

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

    public static final List<String> OPTION_APPROVAL_HEADERS = List.of(
            "approval_a", "approval_b", "approval_c", "approval_d"
    );

    private static final List<String> CITATION_HEADERS = List.of(
            "citation_a", "citation_b", "citation_c", "citation_d"
    );

    public static final List<String> EXTENDED_TEMPLATE_HEADERS = buildExtendedHeaders();

    private final QuestionRepository questionRepository;
    private final QuestionVerificationService verificationService;
    private final DocumentChunkRepository documentChunkRepository;

    public CheckerCsvService(
            QuestionRepository questionRepository,
            QuestionVerificationService verificationService
    ) {
        this(questionRepository, verificationService, null);
    }

    @Autowired
    public CheckerCsvService(
            QuestionRepository questionRepository,
            QuestionVerificationService verificationService,
            DocumentChunkRepository documentChunkRepository
    ) {
        this.questionRepository = questionRepository;
        this.verificationService = verificationService;
        this.documentChunkRepository = documentChunkRepository;
    }

    @Transactional(readOnly = true)
    public String exportDraftsCsv(QuestionStatus statusFilter) {
        List<Question> questions = statusFilter == null
                ? questionRepository.findAll()
                : questionRepository.findByStatus(statusFilter);
        Map<Long, List<Long>> chunkIdsByQuestion = resolveCitationChunkIds(questions);
        return exportCsv(questions, chunkIdsByQuestion, "", "", "");
    }

    /**
     * Resolves real active citation chunk IDs for each question from the chunks table using
     * a single batched query keyed by (citation_doc, citation_page) to avoid N+1 round-trips.
     */
    Map<Long, List<Long>> resolveCitationChunkIds(List<Question> questions) {
        if (documentChunkRepository == null || questions == null || questions.isEmpty()) {
            return Map.of();
        }
        Set<String> titles = new HashSet<>();
        Set<Integer> pages = new HashSet<>();
        List<Question> eligible = new ArrayList<>();
        for (Question q : questions) {
            if (q.getId() == null || q.getCitationDoc() == null || q.getCitationDoc().isBlank() || q.getCitationPage() < 1) {
                continue;
            }
            titles.add(q.getCitationDoc().trim().toLowerCase(Locale.ROOT));
            pages.add(q.getCitationPage());
            eligible.add(q);
        }
        if (eligible.isEmpty()) {
            return Map.of();
        }

        List<DocumentChunk> fetchedChunks = documentChunkRepository.findActiveBySourceTitlesAndPages(titles, pages);
        if (fetchedChunks == null || fetchedChunks.isEmpty()) {
            return Map.of();
        }

        Map<DocPageKey, List<DocumentChunk>> chunksByDocPage = new HashMap<>();
        for (DocumentChunk chunk : fetchedChunks) {
            if (chunk.getSource() == null || chunk.getSource().getDocumentTitle() == null) {
                continue;
            }
            DocPageKey key = new DocPageKey(
                    chunk.getSource().getDocumentTitle().trim().toLowerCase(Locale.ROOT),
                    chunk.getPageNumber()
            );
            chunksByDocPage.computeIfAbsent(key, ignored -> new ArrayList<>()).add(chunk);
        }

        Map<Long, List<Long>> result = new HashMap<>();
        for (Question q : eligible) {
            DocPageKey key = new DocPageKey(
                    q.getCitationDoc().trim().toLowerCase(Locale.ROOT),
                    q.getCitationPage()
            );
            List<DocumentChunk> pageChunks = chunksByDocPage.getOrDefault(key, List.of());
            if (pageChunks.isEmpty()) {
                continue;
            }

            String targetClause = normalizeClause(q.getCitationClause());
            List<Long> matchedIds = pageChunks.stream()
                    .filter(c -> !targetClause.isEmpty() && clauseMatches(c, targetClause))
                    .map(DocumentChunk::getId)
                    .filter(id -> id != null)
                    .toList();

            if (matchedIds.isEmpty()) {
                matchedIds = pageChunks.stream()
                        .map(DocumentChunk::getId)
                        .filter(id -> id != null)
                        .toList();
            }
            if (!matchedIds.isEmpty()) {
                result.put(q.getId(), matchedIds);
            }
        }
        return result;
    }

    private record DocPageKey(String titleLower, int pageNumber) {
    }

    private record PendingReview(String checkerName, ReviewDecision verdict, String quotedClause) {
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
        sb.append(String.join(",", EXTENDED_TEMPLATE_HEADERS)).append("\r\n");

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
            // Explicit per-option approval statuses (approval_a..d) defaulting to current status
            for (OptionLabel label : OptionLabel.values()) {
                QuestionOption opt = optionMap.get(label);
                row.add(opt == null || opt.getApprovalStatus() == null ? "" : opt.getApprovalStatus().name());
            }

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
        boolean hasExplicitOptionApprovals;
        if (header.equals(TEMPLATE_HEADERS)) {
            hasExplicitOptionApprovals = false;
        } else if (header.equals(EXTENDED_TEMPLATE_HEADERS)) {
            hasExplicitOptionApprovals = true;
        } else {
            throw new IllegalArgumentException("CSV headers do not match checker_review_template.csv");
        }

        int expectedColumns = header.size();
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
            if (cols.size() != expectedColumns) {
                throw new IllegalArgumentException(
                        "Row " + (r + 1) + " has " + cols.size() + " columns; expected " + expectedColumns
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

            if (question.getStatus() == QuestionStatus.VERIFIED) {
                processed++;
                verifiedCount++;
                continue;
            }

            boolean hasAnyCheckerVerdict = c1Verdict != null || c2Verdict != null;
            if (hasExplicitOptionApprovals) {
                Map<OptionLabel, OptionApprovalStatus> explicitStatuses = parseExplicitOptionApprovals(cols, idx, r + 1);
                for (QuestionOption opt : question.getOptions()) {
                    OptionApprovalStatus explicit = explicitStatuses.get(opt.getOptionLabel());
                    if (explicit != null) {
                        if (explicit == OptionApprovalStatus.APPROVED && !hasAnyCheckerVerdict) {
                            errors.add("Row " + (r + 1) + " (question " + questionId
                                    + "): ignored approval_" + opt.getOptionLabel().name().toLowerCase(Locale.ROOT)
                                    + "=APPROVED because no checker verdict is present");
                            continue;
                        }
                        opt.updateApprovalStatus(explicit);
                    }
                }
            }

            // Never bulk-approve unreviewed options when bothApproved is true.
            // Explicit option rejections always override to REJECTED.
            Set<OptionLabel> rejectedOptions = parseOptionLabels(rejectedLettersRaw, r + 1);
            for (QuestionOption opt : question.getOptions()) {
                if (rejectedOptions.contains(opt.getOptionLabel())) {
                    opt.updateApprovalStatus(OptionApprovalStatus.REJECTED);
                }
            }
            questionRepository.save(question);

            boolean twoDistinctApproves = c1Verdict == ReviewDecision.APPROVED
                    && c2Verdict == ReviewDecision.APPROVED
                    && !c1Name.isEmpty()
                    && !c2Name.isEmpty()
                    && !c1Name.equalsIgnoreCase(c2Name);
            boolean allFourOptionsApproved = rejectedOptions.isEmpty()
                    && question.getOptions().size() == 4
                    && question.getOptions().stream()
                            .allMatch(opt -> opt.getApprovalStatus() == OptionApprovalStatus.APPROVED);
            boolean citationLintBlocked = false;
            if (twoDistinctApproves && allFourOptionsApproved) {
                List<String> lintIssues = collectCitationLintIssues(cols, idx, c1Clause, c2Clause);
                if (!lintIssues.isEmpty()) {
                    citationLintBlocked = true;
                    errors.add("Row " + (r + 1) + " (question " + questionId + "): kept " + question.getStatus()
                            + " due to citation lint: " + String.join("; ", lintIssues));
                }
            }

            boolean recordedAnyReview = false;
            boolean skippedDuplicateReview = false;
            boolean policyBlocked = false;
            if (!citationLintBlocked) {
                List<PendingReview> toRecord = new ArrayList<>();
                if (c1Verdict != null) {
                    if (c1Name.isEmpty()) {
                        throw new IllegalArgumentException("Row " + (r + 1) + ": checker_1_name is required when verdict is set");
                    }
                    if (verificationService.hasReview(questionId, c1Name)) {
                        skippedDuplicateReview = true;
                    } else {
                        toRecord.add(new PendingReview(c1Name, c1Verdict, c1Clause));
                    }
                }
                if (c2Verdict != null) {
                    if (c2Name.isEmpty()) {
                        throw new IllegalArgumentException("Row " + (r + 1) + ": checker_2_name is required when verdict is set");
                    }
                    if (verificationService.hasReview(questionId, c2Name)) {
                        skippedDuplicateReview = true;
                    } else {
                        toRecord.add(new PendingReview(c2Name, c2Verdict, c2Clause));
                    }
                }

                if (!toRecord.isEmpty()) {
                    Question currentQuestion = question;
                    List<QuestionReview> simulatedPending = toRecord.stream()
                            .map(pr -> new QuestionReview(currentQuestion, pr.checkerName(), pr.verdict(), pr.quotedClause(), notes))
                            .toList();
                    Optional<PyqValidationResult> policyFailure =
                            verificationService.validatePolicyIfPromoting(currentQuestion, simulatedPending);
                    if (policyFailure.isPresent()) {
                        policyBlocked = true;
                        PyqValidationResult failure = policyFailure.get();
                        errors.add("Row " + (r + 1) + " (question " + questionId + "): kept " + question.getStatus()
                                + " due to policy validation: " + failure.rejectionCodes() + " — " + failure.reasons());
                    } else {
                        for (PendingReview pr : toRecord) {
                            try {
                                question = verificationService.recordReview(
                                        questionId, pr.checkerName(), pr.verdict(), pr.quotedClause(), notes
                                );
                                recordedAnyReview = true;
                            } catch (IllegalStateException ex) {
                                if (ex.getMessage() != null && ex.getMessage().contains("PYQ ingestion policy")) {
                                    policyBlocked = true;
                                    errors.add("Row " + (r + 1) + " (question " + questionId + "): kept "
                                            + question.getStatus() + " due to policy validation: " + ex.getMessage());
                                    break;
                                }
                                throw ex;
                            }
                        }
                    }
                }
            }

            // If option letters were rejected even without a checker verdict, still reject the question
            if (!rejectedOptions.isEmpty() && question.getStatus() != QuestionStatus.REJECTED) {
                question.updateStatus(QuestionStatus.REJECTED);
                question = questionRepository.save(question);
            }

            boolean bothApproved = c1Verdict == ReviewDecision.APPROVED
                    && c2Verdict == ReviewDecision.APPROVED
                    && !c1Name.isEmpty()
                    && !c2Name.isEmpty()
                    && !c1Clause.isEmpty()
                    && !c2Clause.isEmpty()
                    && rejectedOptions.isEmpty();
            if (bothApproved && !policyBlocked && !(skippedDuplicateReview && !recordedAnyReview) && question.getStatus() != QuestionStatus.VERIFIED) {
                List<OptionLabel> unapproved = question.getOptions().stream()
                        .filter(opt -> opt.getApprovalStatus() != OptionApprovalStatus.APPROVED)
                        .map(QuestionOption::getOptionLabel)
                        .sorted()
                        .toList();
                if (!unapproved.isEmpty()) {
                    errors.add("Row " + (r + 1) + " (question " + questionId + "): kept " + question.getStatus()
                            + " because options " + unapproved + " are not individually APPROVED");
                }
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

    private static List<String> buildExtendedHeaders() {
        List<String> all = new ArrayList<>(TEMPLATE_HEADERS);
        all.addAll(OPTION_APPROVAL_HEADERS);
        return List.copyOf(all);
    }

    private static List<String> collectCitationLintIssues(
            List<String> cols,
            Map<String, Integer> idx,
            String c1Clause,
            String c2Clause
    ) {
        List<String> issues = new ArrayList<>();
        if (c1Clause.isBlank()) {
            issues.add("checker_1_quoted_clause is blank");
        }
        if (c2Clause.isBlank()) {
            issues.add("checker_2_quoted_clause is blank");
        }
        for (String colName : CITATION_HEADERS) {
            String issue = checkCitationLint(colName, cell(cols, idx, colName));
            if (issue != null) {
                issues.add(issue);
            }
        }
        return issues;
    }

    private static String checkCitationLint(String colName, String citation) {
        if (citation.isBlank()) {
            return colName + " is blank";
        }
        if (isGenericCitationToken(citation)) {
            return colName + " is generic ('" + citation + "')";
        }
        // Exported CSV format: "<doc> | <clause> | p.<page> | <url>"
        String[] parts = citation.split("\\|", -1);
        if (parts.length == 4) {
            String clause = parts[1].trim();
            if (clause.isEmpty()) {
                return colName + " has blank clause ('" + citation + "')";
            }
            if (isGenericCitationToken(clause)) {
                return colName + " has generic clause ('" + citation + "')";
            }
        }
        return null;
    }

    private static boolean isGenericCitationToken(String value) {
        String upper = value.trim().toUpperCase(Locale.ROOT);
        return upper.equals("PART II")
                || upper.endsWith("PART II")
                || upper.equals("UNSPECIFIED")
                || upper.endsWith("UNSPECIFIED");
    }

    private static Map<OptionLabel, OptionApprovalStatus> parseExplicitOptionApprovals(
            List<String> cols,
            Map<String, Integer> idx,
            int rowNumber
    ) {
        Map<OptionLabel, OptionApprovalStatus> statuses = new EnumMap<>(OptionLabel.class);
        for (OptionLabel label : OptionLabel.values()) {
            String colName = "approval_" + label.name().toLowerCase(Locale.ROOT);
            String raw = cell(cols, idx, colName);
            if (raw.isEmpty()) {
                continue;
            }
            try {
                statuses.put(label, OptionApprovalStatus.valueOf(raw.toUpperCase(Locale.ROOT)));
            } catch (IllegalArgumentException ex) {
                throw new IllegalArgumentException(
                        "Row " + rowNumber + ": invalid " + colName + " '" + raw
                                + "' (expected PENDING, APPROVED, or REJECTED)"
                );
            }
        }
        return statuses;
    }

    private static boolean clauseMatches(DocumentChunk chunk, String normalizedTargetClause) {
        String chunkClause = normalizeClause(chunk.getClauseRef());
        if (!chunkClause.isEmpty() && (chunkClause.contains(normalizedTargetClause) || normalizedTargetClause.contains(chunkClause))) {
            return true;
        }
        String chunkContent = normalizeClause(chunk.getContent());
        return !chunkContent.isEmpty() && chunkContent.contains(normalizedTargetClause);
    }

    private static String normalizeClause(String value) {
        if (value == null || value.isBlank()) {
            return "";
        }
        return value.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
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

    static String escapeCsv(String value) {
        if (value == null) {
            return "";
        }
        String safe = value;
        if (!safe.isEmpty()) {
            int firstNonWs = 0;
            while (firstNonWs < safe.length() && Character.isWhitespace(safe.charAt(firstNonWs))) {
                firstNonWs++;
            }
            if (firstNonWs < safe.length()) {
                String leading = safe.substring(0, firstNonWs);
                String body = EMBEDDED_FORMULA_PATTERN.matcher(safe.substring(firstNonWs)).replaceAll("$1'$2");
                safe = leading + body;
            }
            if (needsLeadingFormulaQuote(safe, firstNonWs)) {
                safe = "'" + safe;
            }
        }
        boolean needsQuotes = safe.contains(",") || safe.contains("\"")
                || safe.contains("\n") || safe.contains("\r");
        if (!needsQuotes) {
            return safe;
        }
        return "\"" + safe.replace("\"", "\"\"") + "\"";
    }

    private static boolean needsLeadingFormulaQuote(String safe, int firstNonWs) {
        char first = safe.charAt(0);
        if (first == '\t' || first == '\r' || first == '\n') {
            return true;
        }
        if (firstNonWs < safe.length()) {
            char ch = safe.charAt(firstNonWs);
            return ch == '=' || ch == '+' || ch == '-' || ch == '@';
        }
        return false;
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
