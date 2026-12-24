package com.dakprep.pyq;

import com.dakprep.draft.McqDraftValidator;
import com.dakprep.ingest.ManifestEntry;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Executable guardrail enforcing docs/agent-runs/02_pyq_ingestion_policy.md in Java without a DB migration.
 * Separates untrusted {@link RawPyqRecord} intake from production {@link VerifiedQuestionCandidate} eligibility.
 */
public class PyqIngestionPolicyValidator {

    public static final LocalDate PO_ACT_2023_EFFECTIVE = LocalDate.of(2024, 6, 18);
    public static final LocalDate PO_RULES_REG_2024_EFFECTIVE = LocalDate.of(2024, 12, 16);
    public static final LocalDate IT_2_0_APT_LAUNCH = LocalDate.of(2025, 8, 19);
    public static final LocalDate IPGX_GAZETTE_EFFECTIVE = LocalDate.of(2026, 12, 21);

    public static final double MIN_OCR_CONFIDENCE_EN = 0.90;
    public static final double MIN_OCR_CONFIDENCE_INDIC = 0.95;

    private static final Pattern SHA256_PATTERN = Pattern.compile("^[A-Fa-f0-9]{64}$");
    private static final Pattern CONFIRMED_IPGX_HOST_PATTERN = Pattern.compile(
            "^(?:(?:[a-z0-9-]+\\.)*egazette\\.gov\\.in|(?:[a-z0-9-]+\\.)*indiapost\\.gov\\.in)$"
    );
    private static final Pattern TITLE_EFFECTIVE_DATE_PATTERN = Pattern.compile(
            "\\beff\\.?\\s*(\\d{2}-\\d{2}-\\d{4})\\b",
            Pattern.CASE_INSENSITIVE
    );
    private static final DateTimeFormatter EFFECTIVE_DATE_FORMATTER =
            DateTimeFormatter.ofPattern("dd-MM-uuuu").withResolverStyle(ResolverStyle.STRICT);

    private static final Set<String> INDIC_LANGUAGES = Set.of("hi", "te", "mr");

    private static final Set<String> PO_ACT_KEYWORDS = Set.of(
            "1898", "indian post office act", "exclusive privilege", "interception", "detention",
            "post office act 2023", "po_act_2023", "भारतीय डाकघर अधिनियम"
    );
    private static final Set<String> PO_RULES_KEYWORDS = Set.of(
            "1933", "indian post office rules", "po guide part i", "1985", "post office rules 2024",
            "post office regulations 2024", "po_rules_reg_2024", "registered newspaper", "book packet",
            "redirection fee", "registered post", "money order", "vpp", "value payable",
            "पंजीकृत समाचार पत्र", "डाक शुल्क"
    );
    private static final Set<String> IT_2_0_KEYWORDS = Set.of(
            "it 2.0", "it_2_0", "apt", "csi", "sap", "mccamish", "darpan", "rict", "digipin", "dak mitra"
    );
    private static final Set<String> SB_KEYWORDS = Set.of(
            "sb order", "interest rate", "scss", "ppf", "ssa", "nsc", "kvp", "mssc", "silent account",
            "tds", "194n", "nomination", "posb", "ब्याज दर", "नामांकन"
    );
    private static final Set<String> PLI_KEYWORDS = Set.of(
            "pli", "rpli", "bonus", "sum assured", "yugal", "gram priya", "santosh", "suraksha", "suvidha", "बोनस"
    );
    private static final Set<String> IPGX_KEYWORDS = Set.of(
            "ipgx", "india post global express"
    );
    private static final Set<String> OTHER_UNCONFIRMED_PRODUCT_KEYWORDS = Set.of(
            "dhl", "export conclave"
    );
    private static final Set<String> UNCONFIRMED_PRODUCT_KEYWORDS = Set.of(
            "ipgx", "india post global express", "dhl", "export conclave"
    );

    private static final List<Pattern> PO_ACT_PATTERNS = compileKeywordPatterns(PO_ACT_KEYWORDS);
    private static final List<Pattern> PO_RULES_PATTERNS = compileKeywordPatterns(PO_RULES_KEYWORDS);
    private static final List<Pattern> IT_2_0_PATTERNS = compileKeywordPatterns(IT_2_0_KEYWORDS);
    private static final List<Pattern> SB_PATTERNS = compileKeywordPatterns(SB_KEYWORDS);
    private static final List<Pattern> PLI_PATTERNS = compileKeywordPatterns(PLI_KEYWORDS);
    private static final List<Pattern> IPGX_PATTERNS = compileKeywordPatterns(IPGX_KEYWORDS);
    private static final List<Pattern> OTHER_UNCONFIRMED_PRODUCT_PATTERNS =
            compileKeywordPatterns(OTHER_UNCONFIRMED_PRODUCT_KEYWORDS);
    private static final List<Pattern> UNCONFIRMED_PRODUCT_PATTERNS = compileKeywordPatterns(UNCONFIRMED_PRODUCT_KEYWORDS);

    private final ManifestIndex manifestIndex;

    public PyqIngestionPolicyValidator(ManifestIndex manifestIndex) {
        this.manifestIndex = Objects.requireNonNull(manifestIndex, "manifestIndex must not be null");
    }

    public Optional<ManifestEntry> findManifestEntry(String officialDocId) {
        return manifestIndex.find(officialDocId);
    }

    public static boolean containsMojibake(String value) {
        return value != null && value.indexOf('\uFFFD') >= 0;
    }

    /**
     * Validates whether a candidate is eligible for production {@code verified_questions} or golden eval sets.
     */
    public PyqValidationResult validateForVerifiedBank(VerifiedQuestionCandidate candidate) {
        Objects.requireNonNull(candidate, "candidate must not be null");

        List<RejectionCode> codes = new ArrayList<>();
        List<String> reasons = new ArrayList<>();

        // 1. Origin trust check
        SourceOriginType origin = candidate.sourceOriginType();
        if (origin == null) {
            add(codes, reasons, RejectionCode.ERR_UNTRUSTED_ORIGIN, "sourceOriginType is required");
        } else if (origin == SourceOriginType.COMMERCIAL_PROPRIETARY) {
            add(codes, reasons, RejectionCode.ERR_COMMERCIAL_SOURCE_BLOCKED,
                    "Commercial proprietary sources are blocked permanently");
        } else if (origin != SourceOriginType.OFFICIAL_DOP_GOV_IN) {
            add(codes, reasons, RejectionCode.ERR_UNTRUSTED_ORIGIN,
                    "Untrusted sourceOriginType for verified bank: " + origin);
        }

        // 2. Quarantine external blog answer keys / coaching explanations
        if (candidate.externalAnswerKeyPresent() || hasText(candidate.externalExplanationText())) {
            add(codes, reasons, RejectionCode.ERR_EXTERNAL_KEY_LEAK,
                    "External blog answer keys and coaching explanations cannot enter VerifiedQuestionCandidate");
        }

        // 3. Official HTTPS .gov.in / .nic.in URL check
        if (!McqDraftValidator.isAllowedOfficialUrl(candidate.officialSourceUrl())) {
            add(codes, reasons, RejectionCode.ERR_INVALID_OFFICIAL_URL,
                    "officialSourceUrl must be an https:// URL on an exact/proper .gov.in or .nic.in domain");
        }

        // 4. UTF-8 / mojibake check
        if (hasMojibake(candidate.questionText(), candidate.sectionOrClause(),
                candidate.officialDocId(), candidate.externalExplanationText(), candidate.topicTags())) {
            add(codes, reasons, RejectionCode.ERR_NON_UTF8_ENCODING,
                    "Detected Unicode replacement character (U+FFFD) mojibake in candidate text/metadata");
        }

        // 5. Manifest membership + copy-test + SHA-256 + official URL + issueDate cross-check
        Optional<ManifestEntry> entryOpt = Optional.empty();
        if (!hasText(candidate.officialDocId())) {
            add(codes, reasons, RejectionCode.ERR_MISSING_MANIFEST_DOC, "officialDocId is required");
        } else {
            entryOpt = manifestIndex.find(candidate.officialDocId());
            if (entryOpt.isEmpty()) {
                add(codes, reasons, RejectionCode.ERR_MISSING_MANIFEST_DOC,
                        "Document '" + candidate.officialDocId() + "' is not registered in sources_manifest.csv");
            } else {
                ManifestEntry entry = entryOpt.get();
                if (!manifestIndex.hasPassedCopyTest(candidate.officialDocId())) {
                    add(codes, reasons, RejectionCode.ERR_PENDING_COPY_TEST,
                            "Document '" + candidate.officialDocId() + "' has not passed text_copy_test_passed=YES");
                }
                if (hasText(candidate.contentSha256()) && hasText(entry.sha256Hash())
                        && !entry.sha256Hash().trim().equalsIgnoreCase(candidate.contentSha256().trim())) {
                    add(codes, reasons, RejectionCode.ERR_MISSING_CITATION_LOCATOR,
                            "contentSha256 does not match sources_manifest.csv sha256_hash for '" + candidate.officialDocId() + "'");
                }
                if (hasText(candidate.officialSourceUrl()) && hasText(entry.officialUrl())
                        && !normalizeUrlForCompare(candidate.officialSourceUrl()).equals(normalizeUrlForCompare(entry.officialUrl()))) {
                    add(codes, reasons, RejectionCode.ERR_INVALID_OFFICIAL_URL,
                            "officialSourceUrl does not match sources_manifest.csv official_url for '" + candidate.officialDocId() + "'");
                }
                LocalDate effectiveEntryDate = resolveEffectiveDate(entry);
                if (entry.issueDate() != null && candidate.ruleEffectiveDate() != null
                        && !candidate.ruleEffectiveDate().equals(entry.issueDate())
                        && !candidate.ruleEffectiveDate().equals(effectiveEntryDate)) {
                    add(codes, reasons, RejectionCode.ERR_RULE_RECHECK_REQUIRED,
                            "ruleEffectiveDate (" + candidate.ruleEffectiveDate()
                                    + ") does not match sources_manifest.csv issue_date (" + entry.issueDate()
                                    + ") for '" + candidate.officialDocId() + "'");
                }
            }
        }

        // 6. Required citation locator fields & content SHA-256
        if (!hasText(candidate.sectionOrClause())
                || candidate.pageNumber() == null || candidate.pageNumber() < 1
                || candidate.ruleEffectiveDate() == null) {
            add(codes, reasons, RejectionCode.ERR_MISSING_CITATION_LOCATOR,
                    "sectionOrClause, pageNumber (>= 1), and ruleEffectiveDate are required");
        }
        if (!hasText(candidate.contentSha256()) || !SHA256_PATTERN.matcher(candidate.contentSha256().trim()).matches()) {
            add(codes, reasons, RejectionCode.ERR_MISSING_CITATION_LOCATOR,
                    "contentSha256 must be a valid 64-character hex SHA-256 digest");
        }

        // 7. OCR confidence gate (0.90 EN / 0.95 Indic; must be finite and in [0.0, 1.0])
        double minOcr = requiredOcrThreshold(candidate.language());
        if (!isFiniteInUnitInterval(candidate.ocrConfidence())) {
            add(codes, reasons, RejectionCode.ERR_LOW_OCR,
                    "ocrConfidence must be a finite number in [0.0, 1.0] and >= " + minOcr);
        } else if (candidate.ocrConfidence() < minOcr) {
            add(codes, reasons, RejectionCode.ERR_LOW_OCR,
                    "ocrConfidence " + candidate.ocrConfidence() + " is below required threshold " + minOcr
                            + " for language '" + normalizeLang(candidate.language()) + "'");
        }

        // 8. Staleness & regulatory cutoff check (prefer manifest issueDate when matched)
        Set<RuleChangeTag> detectedTags = detectRuleChangeTags(
                candidate.ruleChangeTags(),
                candidate.topicTags(),
                candidate.questionText()
        );
        StalenessFlag effectiveStaleness = candidate.stalenessFlag() == null
                ? StalenessFlag.NEEDS_RULE_RECHECK
                : candidate.stalenessFlag();

        if (detectedTags.contains(RuleChangeTag.UNCONFIRMED_NEW_PRODUCT)) {
            boolean confirmedGazetteIpgx = origin == SourceOriginType.OFFICIAL_DOP_GOV_IN
                    && isConfirmedGazetteIpgxCandidate(
                            entryOpt.orElse(null),
                            candidate.officialSourceUrl(),
                            candidate.ruleChangeTags(),
                            candidate.topicTags(),
                            candidate.questionText()
                    );
            if (confirmedGazetteIpgx) {
                detectedTags.remove(RuleChangeTag.UNCONFIRMED_NEW_PRODUCT);
            } else {
                effectiveStaleness = StalenessFlag.UNCONFIRMED_CIRCULAR;
                add(codes, reasons, RejectionCode.ERR_UNCONFIRMED_PRODUCT_RULE,
                        "Unconfirmed new product rule (e.g. IPGX) cannot enter verified bank");
            }
        }

        if (effectiveStaleness != StalenessFlag.NONE) {
            add(codes, reasons, RejectionCode.ERR_RULE_RECHECK_REQUIRED,
                    "stalenessFlag is " + effectiveStaleness + "; must be NONE after post-cutoff verification");
        }

        LocalDate authoritativeRuleDate = entryOpt
                .map(PyqIngestionPolicyValidator::resolveEffectiveDate)
                .filter(Objects::nonNull)
                .orElse(candidate.ruleEffectiveDate());
        if (needsRuleRecheck(detectedTags, candidate.examDate(), authoritativeRuleDate)) {
            effectiveStaleness = StalenessFlag.NEEDS_RULE_RECHECK;
            add(codes, reasons, RejectionCode.ERR_RULE_RECHECK_REQUIRED,
                    "Pre-cutoff PYQ or rule-change-tagged topic requires post-cutoff verification (NEEDS_RULE_RECHECK)");
        }

        // 9. Checker approval requirement (accept APPROVED and VERIFIED)
        if (candidate.checkerStatus() != CheckerStatus.APPROVED
                && candidate.checkerStatus() != CheckerStatus.VERIFIED) {
            add(codes, reasons, RejectionCode.ERR_INCOMPLETE_DUAL_CHECK,
                    "checkerStatus must be APPROVED or VERIFIED (found " + candidate.checkerStatus() + ")");
        }

        boolean eligible = codes.isEmpty();
        CheckerStatus resultingStatus = determineStatus(eligible, codes, effectiveStaleness);
        return new PyqValidationResult(eligible, resultingStatus, effectiveStaleness, detectedTags, codes, reasons);
    }

    /**
     * Classifies and quarantines an untrusted {@link RawPyqRecord} at staging intake.
     * Raw PYQs are NEVER vector-eligible and external blog keys/explanations must remain quarantined/stripped.
     */
    public PyqValidationResult quarantineRawPyq(RawPyqRecord raw) {
        Objects.requireNonNull(raw, "raw must not be null");

        List<RejectionCode> codes = new ArrayList<>();
        List<String> reasons = new ArrayList<>();

        if (raw.vectorEligible()) {
            add(codes, reasons, RejectionCode.ERR_UNTRUSTED_ORIGIN, "Raw PYQ records must have vectorEligible=false");
        }
        if (raw.sourceOriginType() == SourceOriginType.COMMERCIAL_PROPRIETARY) {
            add(codes, reasons, RejectionCode.ERR_COMMERCIAL_SOURCE_BLOCKED,
                    "Commercial proprietary source blocked at intake");
        } else if (raw.sourceOriginType() == SourceOriginType.EXTERNAL_BLOG_PORTAL
                || raw.sourceOriginType() == SourceOriginType.COACHING_GUIDE
                || raw.sourceOriginType() == SourceOriginType.UNREGISTERED_FILE) {
            add(codes, reasons, RejectionCode.ERR_UNTRUSTED_ORIGIN,
                    "Untrusted raw intake origin: " + raw.sourceOriginType());
            if (!raw.externalAnswerKeyQuarantined() || !raw.externalExplanationStripped()) {
                add(codes, reasons, RejectionCode.ERR_EXTERNAL_KEY_LEAK,
                        "External answer key/explanation must be quarantined and stripped at intake");
            }
        }

        // Always inspect fetchedFromUrl even when sourceOriginType claims OFFICIAL_DOP_GOV_IN
        if (hasText(raw.fetchedFromUrl()) && !McqDraftValidator.isAllowedOfficialUrl(raw.fetchedFromUrl())) {
            add(codes, reasons, RejectionCode.ERR_UNTRUSTED_ORIGIN,
                    "fetchedFromUrl is not an allowed official https:// .gov.in/.nic.in URL: " + raw.fetchedFromUrl());
            add(codes, reasons, RejectionCode.ERR_INVALID_OFFICIAL_URL,
                    "fetchedFromUrl must be an https:// URL on an exact/proper .gov.in or .nic.in domain");
            if (!raw.externalAnswerKeyQuarantined() || !raw.externalExplanationStripped()) {
                add(codes, reasons, RejectionCode.ERR_EXTERNAL_KEY_LEAK,
                        "External answer key/explanation from untrusted fetchedFromUrl must be quarantined and stripped at intake");
            }
        }

        if (hasText(raw.resolvedOfficialUrl()) && !McqDraftValidator.isAllowedOfficialUrl(raw.resolvedOfficialUrl())) {
            add(codes, reasons, RejectionCode.ERR_INVALID_OFFICIAL_URL,
                    "resolvedOfficialUrl must be an https:// URL on .gov.in or .nic.in");
        }

        if (hasMojibake(raw.rawStem(), raw.sectionOrClause(), raw.officialDocId(), null, raw.topicTags())) {
            add(codes, reasons, RejectionCode.ERR_NON_UTF8_ENCODING,
                    "Detected Unicode replacement character (U+FFFD) mojibake in raw PYQ record");
        }

        Optional<ManifestEntry> entryOpt = hasText(raw.officialDocId())
                ? manifestIndex.find(raw.officialDocId())
                : Optional.empty();
        if (entryOpt.isEmpty()) {
            add(codes, reasons, RejectionCode.ERR_MISSING_MANIFEST_DOC,
                    "officialDocId missing or absent from sources_manifest.csv");
        } else {
            ManifestEntry entry = entryOpt.get();
            if (!manifestIndex.hasPassedCopyTest(raw.officialDocId())) {
                add(codes, reasons, RejectionCode.ERR_PENDING_COPY_TEST,
                        "officialDocId has not passed copy test");
            }
            if (hasText(raw.resolvedOfficialUrl()) && hasText(entry.officialUrl())
                    && !normalizeUrlForCompare(raw.resolvedOfficialUrl()).equals(normalizeUrlForCompare(entry.officialUrl()))) {
                add(codes, reasons, RejectionCode.ERR_INVALID_OFFICIAL_URL,
                        "resolvedOfficialUrl does not match sources_manifest.csv official_url");
            }
            LocalDate effectiveEntryDate = resolveEffectiveDate(entry);
            if (entry.issueDate() != null && raw.ruleEffectiveDate() != null
                    && !raw.ruleEffectiveDate().equals(entry.issueDate())
                    && !raw.ruleEffectiveDate().equals(effectiveEntryDate)) {
                add(codes, reasons, RejectionCode.ERR_RULE_RECHECK_REQUIRED,
                        "ruleEffectiveDate does not match sources_manifest.csv issue_date");
            }
        }

        double minOcr = requiredOcrThreshold(raw.language());
        if (raw.extractionMethod() == ExtractionMethod.OCR) {
            if (!isFiniteInUnitInterval(raw.ocrConfidence()) || raw.ocrConfidence() < minOcr) {
                add(codes, reasons, RejectionCode.ERR_LOW_OCR,
                        "OCR confidence must be finite in [0.0, 1.0] and >= " + minOcr
                                + " for language '" + normalizeLang(raw.language()) + "'");
            }
        } else if (raw.ocrConfidence() != null && !isFiniteInUnitInterval(raw.ocrConfidence())) {
            add(codes, reasons, RejectionCode.ERR_LOW_OCR,
                    "ocrConfidence must be finite in [0.0, 1.0] when provided");
        }

        LocalDate examDate = raw.examDate() != null ? raw.examDate() : LocalDate.of(raw.examYear(), 1, 1);
        LocalDate authoritativeRuleDate = entryOpt
                .map(PyqIngestionPolicyValidator::resolveEffectiveDate)
                .filter(Objects::nonNull)
                .orElse(raw.ruleEffectiveDate());
        Set<RuleChangeTag> detectedTags = detectRuleChangeTags(raw.ruleChangeTags(), raw.topicTags(), raw.rawStem());
        StalenessFlag effectiveStaleness = raw.stalenessFlag() == null ? StalenessFlag.NONE : raw.stalenessFlag();
        if (detectedTags.contains(RuleChangeTag.UNCONFIRMED_NEW_PRODUCT)) {
            boolean confirmedGazetteIpgx = raw.sourceOriginType() == SourceOriginType.OFFICIAL_DOP_GOV_IN
                    && (!hasText(raw.fetchedFromUrl()) || McqDraftValidator.isAllowedOfficialUrl(raw.fetchedFromUrl()))
                    && isConfirmedGazetteIpgxCandidate(
                            entryOpt.orElse(null),
                            raw.resolvedOfficialUrl(),
                            raw.ruleChangeTags(),
                            raw.topicTags(),
                            raw.rawStem()
                    );
            if (confirmedGazetteIpgx) {
                detectedTags.remove(RuleChangeTag.UNCONFIRMED_NEW_PRODUCT);
            } else {
                effectiveStaleness = StalenessFlag.UNCONFIRMED_CIRCULAR;
                add(codes, reasons, RejectionCode.ERR_UNCONFIRMED_PRODUCT_RULE, "Unconfirmed new product rule");
            }
        } else if (needsRuleRecheck(detectedTags, examDate, authoritativeRuleDate)) {
            effectiveStaleness = StalenessFlag.NEEDS_RULE_RECHECK;
            add(codes, reasons, RejectionCode.ERR_RULE_RECHECK_REQUIRED,
                    "Pre-cutoff PYQ or rule-change-tagged topic quarantined as NEEDS_RULE_RECHECK");
        }

        CheckerStatus status;
        if (codes.contains(RejectionCode.ERR_COMMERCIAL_SOURCE_BLOCKED)) {
            status = CheckerStatus.REJECTED;
        } else if (codes.contains(RejectionCode.ERR_LOW_OCR)) {
            status = CheckerStatus.LOW_OCR_HOLD;
        } else if (codes.contains(RejectionCode.ERR_RULE_RECHECK_REQUIRED)
                || codes.contains(RejectionCode.ERR_UNCONFIRMED_PRODUCT_RULE)) {
            status = CheckerStatus.NEEDS_RULE_RECHECK;
        } else if (codes.contains(RejectionCode.ERR_MISSING_MANIFEST_DOC)) {
            status = CheckerStatus.MISSING_SOURCE_HOLD;
        } else if (codes.isEmpty()) {
            status = CheckerStatus.READY_FOR_OFFICIAL_DRAFTING;
        } else {
            status = CheckerStatus.QUARANTINED;
        }

        return new PyqValidationResult(
                codes.isEmpty(),
                status,
                effectiveStaleness,
                detectedTags,
                codes,
                reasons
        );
    }

    public static double requiredOcrThreshold(String language) {
        return INDIC_LANGUAGES.contains(normalizeLang(language))
                ? MIN_OCR_CONFIDENCE_INDIC
                : MIN_OCR_CONFIDENCE_EN;
    }

    private static boolean isConfirmedGazetteIpgxCandidate(
            ManifestEntry entry,
            String officialSourceUrl,
            Set<RuleChangeTag> explicitTags,
            Set<String> topicTags,
            String text
    ) {
        if (entry == null) {
            return false;
        }
        if (explicitTags != null && explicitTags.contains(RuleChangeTag.UNCONFIRMED_NEW_PRODUCT)) {
            return false;
        }
        boolean passedCopyTest = "YES".equalsIgnoreCase(
                entry.textCopyTestPassed() == null ? "" : entry.textCopyTestPassed().trim()
        );
        if (!passedCopyTest || entry.issueDate() == null || entry.issueDate().isBefore(IPGX_GAZETTE_EFFECTIVE)) {
            return false;
        }
        if (!isConfirmedIpgxOfficialUrl(entry.officialUrl()) || !isConfirmedIpgxOfficialUrl(officialSourceUrl)) {
            return false;
        }
        String combined = buildTagCorpus(topicTags, text);
        return matchesAny(combined, IPGX_PATTERNS) && !matchesAny(combined, OTHER_UNCONFIRMED_PRODUCT_PATTERNS);
    }

    private static boolean isConfirmedIpgxOfficialUrl(String url) {
        if (!McqDraftValidator.isAllowedOfficialUrl(url)) {
            return false;
        }
        try {
            String host = java.net.URI.create(url.trim()).getHost();
            return host != null && CONFIRMED_IPGX_HOST_PATTERN.matcher(host.toLowerCase(Locale.ROOT)).matches();
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    private static String buildTagCorpus(Set<String> topicTags, String text) {
        StringBuilder corpus = new StringBuilder();
        if (text != null) {
            corpus.append(text.toLowerCase(Locale.ROOT)).append(' ');
        }
        if (topicTags != null) {
            for (String t : topicTags) {
                if (t != null) {
                    corpus.append(t.toLowerCase(Locale.ROOT)).append(' ');
                }
            }
        }
        return corpus.toString();
    }

    static Set<RuleChangeTag> detectRuleChangeTags(
            Set<RuleChangeTag> explicitTags,
            Set<String> topicTags,
            String text
    ) {
        Set<RuleChangeTag> tags = EnumSet.noneOf(RuleChangeTag.class);
        if (explicitTags != null) {
            tags.addAll(explicitTags);
        }

        StringBuilder corpus = new StringBuilder();
        if (text != null) {
            corpus.append(text.toLowerCase(Locale.ROOT)).append(' ');
        }
        if (topicTags != null) {
            for (String t : topicTags) {
                if (t != null) {
                    corpus.append(t.toLowerCase(Locale.ROOT)).append(' ');
                }
            }
        }
        String combined = corpus.toString();

        if (matchesAny(combined, PO_ACT_PATTERNS)) {
            tags.add(RuleChangeTag.PO_ACT_2023);
        }
        if (matchesAny(combined, PO_RULES_PATTERNS)) {
            tags.add(RuleChangeTag.PO_RULES_REG_2024);
        }
        if (matchesAny(combined, IT_2_0_PATTERNS)) {
            tags.add(RuleChangeTag.IT_2_0_APT);
        }
        if (matchesAny(combined, SB_PATTERNS)) {
            tags.add(RuleChangeTag.SB_ORDER_RATE_LIMIT);
        }
        if (matchesAny(combined, PLI_PATTERNS)) {
            tags.add(RuleChangeTag.PLI_RPLI_CIRCULAR);
        }
        if (matchesAny(combined, UNCONFIRMED_PRODUCT_PATTERNS)) {
            tags.add(RuleChangeTag.UNCONFIRMED_NEW_PRODUCT);
        }
        return tags;
    }

    /**
     * Resolves an entry's authoritative effective date for cutoff comparisons.
     * For statutes whose Gazette publication {@code issue_date} precedes commencement
     * (e.g., Post Office Act, 2023 published 24-12-2023 with {@code eff. 18-06-2024} in the title),
     * uses the commencement date from {@code documentTitle} when it is valid and not before {@code issueDate}.
     * Never reads free-form {@code notes} so historical documents mentioning newer laws stay pre-cutoff.
     */
    static LocalDate resolveEffectiveDate(ManifestEntry entry) {
        if (entry == null) {
            return null;
        }
        if (hasText(entry.documentTitle())) {
            Matcher matcher = TITLE_EFFECTIVE_DATE_PATTERN.matcher(entry.documentTitle());
            if (matcher.find()) {
                try {
                    LocalDate effDate = LocalDate.parse(matcher.group(1), EFFECTIVE_DATE_FORMATTER);
                    if (entry.issueDate() == null || !effDate.isBefore(entry.issueDate())) {
                        return effDate;
                    }
                } catch (DateTimeParseException ignored) {
                    // Fall back to manifest issueDate
                }
            }
        }
        return entry.issueDate();
    }

    private static boolean needsRuleRecheck(
            Set<RuleChangeTag> tags,
            LocalDate examDate,
            LocalDate ruleEffectiveDate
    ) {
        if (tags.contains(RuleChangeTag.PO_ACT_2023)
                && (ruleEffectiveDate == null || ruleEffectiveDate.isBefore(PO_ACT_2023_EFFECTIVE))) {
            return true;
        }
        if (tags.contains(RuleChangeTag.PO_RULES_REG_2024)
                && (ruleEffectiveDate == null || ruleEffectiveDate.isBefore(PO_RULES_REG_2024_EFFECTIVE))) {
            return true;
        }
        if (tags.contains(RuleChangeTag.IT_2_0_APT)
                && (ruleEffectiveDate == null || ruleEffectiveDate.isBefore(IT_2_0_APT_LAUNCH))) {
            return true;
        }
        if (examDate != null && examDate.isBefore(PO_RULES_REG_2024_EFFECTIVE)
                && (ruleEffectiveDate == null || ruleEffectiveDate.isBefore(PO_RULES_REG_2024_EFFECTIVE))) {
            return true;
        }
        if ((tags.contains(RuleChangeTag.SB_ORDER_RATE_LIMIT) || tags.contains(RuleChangeTag.PLI_RPLI_CIRCULAR))
                && (ruleEffectiveDate == null || ruleEffectiveDate.isBefore(PO_RULES_REG_2024_EFFECTIVE))) {
            return true;
        }
        return false;
    }

    private static CheckerStatus determineStatus(
            boolean eligible,
            List<RejectionCode> codes,
            StalenessFlag effectiveStaleness
    ) {
        if (eligible) {
            return CheckerStatus.APPROVED;
        }
        if (codes.contains(RejectionCode.ERR_COMMERCIAL_SOURCE_BLOCKED)
                || codes.contains(RejectionCode.ERR_EXTERNAL_KEY_LEAK)
                || codes.contains(RejectionCode.ERR_INVALID_OFFICIAL_URL)
                || codes.contains(RejectionCode.ERR_UNTRUSTED_ORIGIN)) {
            return CheckerStatus.REJECTED;
        }
        if (codes.contains(RejectionCode.ERR_LOW_OCR)) {
            return CheckerStatus.LOW_OCR_HOLD;
        }
        if (codes.contains(RejectionCode.ERR_RULE_RECHECK_REQUIRED)
                || codes.contains(RejectionCode.ERR_UNCONFIRMED_PRODUCT_RULE)
                || effectiveStaleness == StalenessFlag.NEEDS_RULE_RECHECK) {
            return CheckerStatus.NEEDS_RULE_RECHECK;
        }
        if (codes.contains(RejectionCode.ERR_MISSING_MANIFEST_DOC)) {
            return CheckerStatus.MISSING_SOURCE_HOLD;
        }
        return CheckerStatus.QUARANTINED;
    }

    private static List<Pattern> compileKeywordPatterns(Set<String> keywords) {
        return keywords.stream()
                .map(keyword -> Pattern.compile(
                        "(?<![\\p{L}\\p{M}\\p{N}])" + Pattern.quote(keyword) + "(?![\\p{L}\\p{M}\\p{N}])",
                        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE
                ))
                .toList();
    }

    private static boolean matchesAny(String haystack, List<Pattern> patterns) {
        for (Pattern pattern : patterns) {
            if (pattern.matcher(haystack).find()) {
                return true;
            }
        }
        return false;
    }

    private static boolean isFiniteInUnitInterval(Double value) {
        return value != null && Double.isFinite(value) && value >= 0.0 && value <= 1.0;
    }

    private static boolean hasMojibake(String a, String b, String c, String d, Set<String> tags) {
        if (containsMojibake(a) || containsMojibake(b) || containsMojibake(c) || containsMojibake(d)) {
            return true;
        }
        if (tags != null) {
            for (String tag : tags) {
                if (containsMojibake(tag)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static String normalizeUrlForCompare(String url) {
        String trimmed = url.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        return trimmed;
    }

    private static String normalizeLang(String language) {
        if (language == null || language.isBlank()) {
            return "en";
        }
        String normalized = language.trim().toLowerCase(Locale.ROOT).replace('_', '-');
        int dash = normalized.indexOf('-');
        return dash > 0 ? normalized.substring(0, dash) : normalized;
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static void add(List<RejectionCode> codes, List<String> reasons, RejectionCode code, String reason) {
        if (!codes.contains(code)) {
            codes.add(code);
        }
        reasons.add(reason);
    }
}
