package com.dakprep.pyq;

import com.dakprep.ingest.ManifestEntry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class PyqIngestionPolicyValidatorTest {

    private static final String VALID_SHA256 = "14291118696898EA338FAE8E2D20F526DCED319AF3E38464CA766314620BD246";
    private static final String PO_GUIDE_SHA256 = "5DEEB0C1AD4C58587DD94A3AC8B8F5A0CB65E67563BFB2D10FDCAE103D238598";
    private PyqIngestionPolicyValidator validator;

    @BeforeEach
    void setUp() {
        ManifestEntry cbs2026 = new ManifestEntry(
                "cbs2026 Part-I.pdf",
                "POSB CBS Manual, 2026 Part-I",
                "https://www.indiapost.gov.in/documents/guidelines",
                LocalDate.of(2026, 11, 17),
                "2026-Part-I",
                VALID_SHA256,
                "YES",
                "Verified official source"
        );
        ManifestEntry poGuide1985 = new ManifestEntry(
                "po guide 1.pdf",
                "Post Office Guide Part I",
                "https://www.indiapost.gov.in/documents/guidelines",
                LocalDate.of(1985, 7, 1),
                "v1",
                PO_GUIDE_SHA256,
                "YES",
                "Historical base edition"
        );
        ManifestEntry pendingCopyTest = new ManifestEntry(
                "pending-scan.pdf",
                "Pending Scanned Circular",
                "https://www.indiapost.gov.in/documents/pending-scan.pdf",
                LocalDate.of(2026, 10, 1),
                "v1",
                "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA",
                "NO",
                "Copy test failed"
        );
        validator = new PyqIngestionPolicyValidator(new ManifestIndex(List.of(cbs2026, poGuide1985, pendingCopyTest)));
    }

    private VerifiedQuestionCandidate validCandidate() {
        return new VerifiedQuestionCandidate(
                "cbs2026 Part-I.pdf",
                "12. Nomination",
                43,
                LocalDate.of(2026, 11, 17),
                0.98,
                CheckerStatus.APPROVED,
                SourceOriginType.OFFICIAL_DOP_GOV_IN,
                "https://www.indiapost.gov.in/documents/guidelines",
                VALID_SHA256,
                StalenessFlag.NONE,
                Set.of(RuleChangeTag.SB_ORDER_RATE_LIMIT),
                47L,
                "When does a nomination take effect in Finacle CBS?",
                "en",
                ExtractionMethod.PDFBOX_TEXT,
                LocalDate.of(2026, 12, 1),
                Set.of("nomination"),
                false,
                null
        );
    }

    @Test
    void validOfficialPostCutoffQuestionPasses() {
        PyqValidationResult result = validator.validateForVerifiedBank(validCandidate());
        assertThat(result.eligible()).isTrue();
        assertThat(result.resultingStatus()).isEqualTo(CheckerStatus.APPROVED);
        assertThat(result.effectiveStalenessFlag()).isEqualTo(StalenessFlag.NONE);
        assertThat(result.rejectionCodes()).isEmpty();
    }

    @Test
    void edgeCaseA_scannedHindiPdfWithLowOcrIsRejectedAndQuarantined() {
        VerifiedQuestionCandidate lowOcrHindi = new VerifiedQuestionCandidate(
                "cbs2026 Part-I.pdf",
                "12. Nomination",
                43,
                LocalDate.of(2026, 11, 17),
                0.78, // below Hindi 0.95 floor (and even EN 0.90 floor)
                CheckerStatus.APPROVED,
                SourceOriginType.OFFICIAL_DOP_GOV_IN,
                "https://www.indiapost.gov.in/documents/guidelines",
                VALID_SHA256,
                StalenessFlag.NONE,
                Set.of(),
                47L,
                "फिनेकल सीबीएस में नामांकन कब प्रभावी होता है?",
                "hi",
                ExtractionMethod.OCR,
                LocalDate.of(2026, 12, 1),
                Set.of(),
                false,
                null
        );

        PyqValidationResult result = validator.validateForVerifiedBank(lowOcrHindi);
        assertThat(result.eligible()).isFalse();
        assertThat(result.resultingStatus()).isEqualTo(CheckerStatus.LOW_OCR_HOLD);
        assertThat(result.rejectionCodes()).contains(RejectionCode.ERR_LOW_OCR);

        RawPyqRecord rawHindi = new RawPyqRecord(
                "RAW-2026-HI01",
                SourceOriginType.OFFICIAL_CIRCLE_NOTIFICATION,
                null,
                "https://westbengalpost.gov.in/ldce.pdf",
                "https://westbengalpost.gov.in/ldce.pdf",
                VALID_SHA256,
                2026,
                LocalDate.of(2026, 5, 1),
                "hi",
                "फिनेकल सीबीएस में नामांकन किस तिथि से प्रभावी होता है?",
                true,
                null,
                true,
                false,
                "cbs2026 Part-I.pdf",
                "12. Nomination",
                43,
                LocalDate.of(2026, 11, 17),
                ExtractionMethod.OCR,
                0.92, // still below Indic 0.95 threshold!
                StalenessFlag.NONE,
                Set.of(),
                Set.of()
        );
        PyqValidationResult rawResult = validator.quarantineRawPyq(rawHindi);
        assertThat(rawResult.eligible()).isFalse();
        assertThat(rawResult.resultingStatus()).isEqualTo(CheckerStatus.LOW_OCR_HOLD);
        assertThat(rawResult.rejectionCodes()).contains(RejectionCode.ERR_LOW_OCR);
    }

    @Test
    void edgeCaseB_2019PyqChangedUnderPoRules2024IsQuarantinedAsNeedsRuleRecheck() {
        RawPyqRecord raw2019 = new RawPyqRecord(
                "RAW-2019-PO01",
                SourceOriginType.EXTERNAL_BLOG_PORTAL,
                "SAPost",
                "https://sapost.blogspot.com/2019/pasa-key.html",
                null,
                VALID_SHA256,
                2019,
                LocalDate.of(2019, 9, 15),
                "en",
                "As per PO Guide Part I (1985), what is the redirection fee for a registered newspaper?",
                true,
                VALID_SHA256,
                true,
                false,
                "po guide 1.pdf",
                "Rule 67",
                40,
                LocalDate.of(1985, 7, 1),
                ExtractionMethod.MANUAL_TRANSCRIPTION,
                1.0,
                StalenessFlag.NONE,
                Set.of(),
                Set.of("po guide part i")
        );

        PyqValidationResult rawResult = validator.quarantineRawPyq(raw2019);
        assertThat(rawResult.eligible()).isFalse();
        assertThat(rawResult.effectiveStalenessFlag()).isEqualTo(StalenessFlag.NEEDS_RULE_RECHECK);
        assertThat(rawResult.resultingStatus()).isEqualTo(CheckerStatus.NEEDS_RULE_RECHECK);
        assertThat(rawResult.detectedRuleChangeTags()).contains(RuleChangeTag.PO_RULES_REG_2024);
        assertThat(rawResult.rejectionCodes())
                .contains(RejectionCode.ERR_RULE_RECHECK_REQUIRED, RejectionCode.ERR_UNTRUSTED_ORIGIN);

        VerifiedQuestionCandidate candidate2019 = new VerifiedQuestionCandidate(
                "po guide 1.pdf",
                "Rule 67",
                40,
                LocalDate.of(1985, 7, 1),
                1.0,
                CheckerStatus.APPROVED,
                SourceOriginType.OFFICIAL_DOP_GOV_IN,
                "https://www.indiapost.gov.in/documents/guidelines",
                VALID_SHA256,
                StalenessFlag.NONE,
                Set.of(RuleChangeTag.PO_RULES_REG_2024),
                null,
                "As per PO Guide Part I (1985), what is the redirection fee?",
                "en",
                ExtractionMethod.PDFBOX_TEXT,
                LocalDate.of(2019, 9, 15),
                Set.of(),
                false,
                null
        );

        PyqValidationResult verifiedResult = validator.validateForVerifiedBank(candidate2019);
        assertThat(verifiedResult.eligible()).isFalse();
        assertThat(verifiedResult.effectiveStalenessFlag()).isEqualTo(StalenessFlag.NEEDS_RULE_RECHECK);
        assertThat(verifiedResult.resultingStatus()).isEqualTo(CheckerStatus.NEEDS_RULE_RECHECK);
        assertThat(verifiedResult.rejectionCodes()).contains(RejectionCode.ERR_RULE_RECHECK_REQUIRED);
    }

    @Test
    void edgeCaseC_blogAnsweredQuestionNotInManifestIsRejected() {
        VerifiedQuestionCandidate blogCandidate = new VerifiedQuestionCandidate(
                "unlisted-blog-summary.pdf",
                "Summary 4",
                12,
                LocalDate.of(2026, 1, 1),
                1.0,
                CheckerStatus.APPROVED,
                SourceOriginType.EXTERNAL_BLOG_PORTAL,
                "https://sapost.blogspot.com/2026/answer-key",
                VALID_SHA256,
                StalenessFlag.NONE,
                Set.of(),
                null,
                "Question sourced from blog portal",
                "en",
                ExtractionMethod.MANUAL_TRANSCRIPTION,
                LocalDate.of(2026, 1, 1),
                Set.of(),
                true,
                "Copied blog explanation text"
        );

        PyqValidationResult result = validator.validateForVerifiedBank(blogCandidate);
        assertThat(result.eligible()).isFalse();
        assertThat(result.resultingStatus()).isEqualTo(CheckerStatus.REJECTED);
        assertThat(result.rejectionCodes()).contains(
                RejectionCode.ERR_UNTRUSTED_ORIGIN,
                RejectionCode.ERR_EXTERNAL_KEY_LEAK,
                RejectionCode.ERR_INVALID_OFFICIAL_URL,
                RejectionCode.ERR_MISSING_MANIFEST_DOC
        );
    }

    @Test
    void rejectsSpoofedAndPlainHttpUrls() {
        VerifiedQuestionCandidate spoofed = new VerifiedQuestionCandidate(
                "cbs2026 Part-I.pdf", "12. Nomination", 43, LocalDate.of(2026, 11, 17),
                0.98, CheckerStatus.APPROVED, SourceOriginType.OFFICIAL_DOP_GOV_IN,
                "https://indiapost.gov.in.evil.com/x.pdf", VALID_SHA256, StalenessFlag.NONE,
                Set.of(), 47L, "Valid question", "en", ExtractionMethod.PDFBOX_TEXT,
                LocalDate.of(2026, 12, 1), Set.of(), false, null
        );
        assertThat(validator.validateForVerifiedBank(spoofed).rejectionCodes())
                .contains(RejectionCode.ERR_INVALID_OFFICIAL_URL);

        VerifiedQuestionCandidate plainHttp = new VerifiedQuestionCandidate(
                "cbs2026 Part-I.pdf", "12. Nomination", 43, LocalDate.of(2026, 11, 17),
                0.98, CheckerStatus.APPROVED, SourceOriginType.OFFICIAL_DOP_GOV_IN,
                "http://www.indiapost.gov.in/x.pdf", VALID_SHA256, StalenessFlag.NONE,
                Set.of(), 47L, "Valid question", "en", ExtractionMethod.PDFBOX_TEXT,
                LocalDate.of(2026, 12, 1), Set.of(), false, null
        );
        assertThat(validator.validateForVerifiedBank(plainHttp).rejectionCodes())
                .contains(RejectionCode.ERR_INVALID_OFFICIAL_URL);
    }

    @Test
    void rejectsDraftStatusAndMissingClauseOrPage() {
        VerifiedQuestionCandidate draft = new VerifiedQuestionCandidate(
                "cbs2026 Part-I.pdf", " ", 0, null,
                0.98, CheckerStatus.DRAFT, SourceOriginType.OFFICIAL_DOP_GOV_IN,
                "https://www.indiapost.gov.in/documents/guidelines", VALID_SHA256, StalenessFlag.NONE,
                Set.of(), 47L, "Valid question", "en", ExtractionMethod.PDFBOX_TEXT,
                LocalDate.of(2026, 12, 1), Set.of(), false, null
        );
        PyqValidationResult result = validator.validateForVerifiedBank(draft);
        assertThat(result.eligible()).isFalse();
        assertThat(result.rejectionCodes()).contains(
                RejectionCode.ERR_MISSING_CITATION_LOCATOR,
                RejectionCode.ERR_INCOMPLETE_DUAL_CHECK
        );
    }

    // --- Agent 4 torture-test bypass regressions (a1-a5, b1-b3, c1-c8) ---

    @Test
    void a1_rejectsHindiOcrMojibakeEvenWithHighConfidence() {
        VerifiedQuestionCandidate candidate = new VerifiedQuestionCandidate(
                "cbs2026 Part-I.pdf", "12. Nomination", 43, LocalDate.of(2026, 11, 17),
                0.99, CheckerStatus.APPROVED, SourceOriginType.OFFICIAL_DOP_GOV_IN,
                "https://www.indiapost.gov.in/documents/guidelines", VALID_SHA256, StalenessFlag.NONE,
                Set.of(), 47L, "नामांकन \uFFFD कब प्रभावी होता है?", "hi", ExtractionMethod.OCR,
                LocalDate.of(2026, 12, 1), Set.of(), false, null
        );
        PyqValidationResult result = validator.validateForVerifiedBank(candidate);
        assertThat(result.eligible()).isFalse();
        assertThat(result.rejectionCodes()).contains(RejectionCode.ERR_NON_UTF8_ENCODING);
    }

    @Test
    void a2_quarantinesRawHindiPdfBoxTextWithMojibakeAndNullConfidence() {
        RawPyqRecord raw = new RawPyqRecord(
                "RAW-A2", SourceOriginType.OFFICIAL_DOP_GOV_IN, null,
                "https://www.indiapost.gov.in/documents/guidelines",
                "https://www.indiapost.gov.in/documents/guidelines",
                VALID_SHA256, 2026, LocalDate.of(2026, 11, 20), "hi",
                "नामांकन \uFFFD नियम", true, null, true, false,
                "cbs2026 Part-I.pdf", "12. Nomination", 43, LocalDate.of(2026, 11, 17),
                ExtractionMethod.PDFBOX_TEXT, null, StalenessFlag.NONE, Set.of(), Set.of()
        );
        PyqValidationResult result = validator.quarantineRawPyq(raw);
        assertThat(result.eligible()).isFalse();
        assertThat(result.resultingStatus()).isEqualTo(CheckerStatus.QUARANTINED);
        assertThat(result.rejectionCodes()).contains(RejectionCode.ERR_NON_UTF8_ENCODING);
    }

    @Test
    void a3_normalizesBcp47IndicLanguageTagBeforeApplyingOcrFloor() {
        VerifiedQuestionCandidate hiInLow = new VerifiedQuestionCandidate(
                "cbs2026 Part-I.pdf", "12. Nomination", 43, LocalDate.of(2026, 11, 17),
                0.91, CheckerStatus.APPROVED, SourceOriginType.OFFICIAL_DOP_GOV_IN,
                "https://www.indiapost.gov.in/documents/guidelines", VALID_SHA256, StalenessFlag.NONE,
                Set.of(), 47L, "Valid question", "hi-IN", ExtractionMethod.OCR,
                LocalDate.of(2026, 12, 1), Set.of(), false, null
        );
        PyqValidationResult resLow = validator.validateForVerifiedBank(hiInLow);
        assertThat(resLow.eligible()).isFalse();
        assertThat(resLow.resultingStatus()).isEqualTo(CheckerStatus.LOW_OCR_HOLD);
        assertThat(resLow.rejectionCodes()).contains(RejectionCode.ERR_LOW_OCR);

        VerifiedQuestionCandidate teInLow = new VerifiedQuestionCandidate(
                "cbs2026 Part-I.pdf", "12. Nomination", 43, LocalDate.of(2026, 11, 17),
                0.94, CheckerStatus.APPROVED, SourceOriginType.OFFICIAL_DOP_GOV_IN,
                "https://www.indiapost.gov.in/documents/guidelines", VALID_SHA256, StalenessFlag.NONE,
                Set.of(), 47L, "Valid question", "te_IN", ExtractionMethod.OCR,
                LocalDate.of(2026, 12, 1), Set.of(), false, null
        );
        assertThat(validator.validateForVerifiedBank(teInLow).rejectionCodes())
                .contains(RejectionCode.ERR_LOW_OCR);

        VerifiedQuestionCandidate hiInOk = new VerifiedQuestionCandidate(
                "cbs2026 Part-I.pdf", "12. Nomination", 43, LocalDate.of(2026, 11, 17),
                0.96, CheckerStatus.APPROVED, SourceOriginType.OFFICIAL_DOP_GOV_IN,
                "https://www.indiapost.gov.in/documents/guidelines", VALID_SHA256, StalenessFlag.NONE,
                Set.of(), 47L, "Valid question", "hi-IN", ExtractionMethod.OCR,
                LocalDate.of(2026, 12, 1), Set.of(), false, null
        );
        assertThat(validator.validateForVerifiedBank(hiInOk).eligible()).isTrue();
    }

    @Test
    void a4_rejectsNonFiniteAndOutOfRangeOcrConfidenceInVerifiedBank() {
        for (double bad : new double[]{Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.NaN, -0.1, 1.5}) {
            VerifiedQuestionCandidate candidate = new VerifiedQuestionCandidate(
                    "cbs2026 Part-I.pdf", "12. Nomination", 43, LocalDate.of(2026, 11, 17),
                    bad, CheckerStatus.APPROVED, SourceOriginType.OFFICIAL_DOP_GOV_IN,
                    "https://www.indiapost.gov.in/documents/guidelines", VALID_SHA256, StalenessFlag.NONE,
                    Set.of(), 47L, "Valid question", "en", ExtractionMethod.OCR,
                    LocalDate.of(2026, 12, 1), Set.of(), false, null
            );
            PyqValidationResult res = validator.validateForVerifiedBank(candidate);
            assertThat(res.eligible()).as("ocrConfidence=%s must fail closed", bad).isFalse();
            assertThat(res.resultingStatus()).isEqualTo(CheckerStatus.LOW_OCR_HOLD);
            assertThat(res.rejectionCodes()).contains(RejectionCode.ERR_LOW_OCR);
        }
    }

    @Test
    void a5_rejectsNonFiniteAndOutOfRangeOcrConfidenceInRawQuarantine() {
        for (double bad : new double[]{Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, -0.5, 1.2}) {
            RawPyqRecord rawOcr = new RawPyqRecord(
                    "RAW-A5", SourceOriginType.OFFICIAL_DOP_GOV_IN, null,
                    "https://www.indiapost.gov.in/documents/guidelines",
                    "https://www.indiapost.gov.in/documents/guidelines",
                    VALID_SHA256, 2026, LocalDate.of(2026, 11, 20), "hi-IN",
                    "Valid stem", true, null, true, false,
                    "cbs2026 Part-I.pdf", "12. Nomination", 43, LocalDate.of(2026, 11, 17),
                    ExtractionMethod.OCR, bad, StalenessFlag.NONE, Set.of(), Set.of()
            );
            PyqValidationResult res = validator.quarantineRawPyq(rawOcr);
            assertThat(res.eligible()).as("raw OCR confidence=%s must fail closed", bad).isFalse();
            assertThat(res.resultingStatus()).isEqualTo(CheckerStatus.LOW_OCR_HOLD);
            assertThat(res.rejectionCodes()).contains(RejectionCode.ERR_LOW_OCR);
        }

        RawPyqRecord rawPdfBoxNan = new RawPyqRecord(
                "RAW-A5B", SourceOriginType.OFFICIAL_DOP_GOV_IN, null,
                "https://www.indiapost.gov.in/documents/guidelines",
                "https://www.indiapost.gov.in/documents/guidelines",
                VALID_SHA256, 2026, LocalDate.of(2026, 11, 20), "en",
                "Valid stem", true, null, true, false,
                "cbs2026 Part-I.pdf", "12. Nomination", 43, LocalDate.of(2026, 11, 17),
                ExtractionMethod.PDFBOX_TEXT, Double.NaN, StalenessFlag.NONE, Set.of(), Set.of()
        );
        assertThat(validator.quarantineRawPyq(rawPdfBoxNan).rejectionCodes()).contains(RejectionCode.ERR_LOW_OCR);
    }

    @Test
    void b1_2019PyqWithSpoofedRuleEffectiveDateAndRegisteredPostVppMoFailsClosed() {
        VerifiedQuestionCandidate candidate = new VerifiedQuestionCandidate(
                "po guide 1.pdf", "Clause 63", 45, LocalDate.of(2025, 1, 1),
                0.99, CheckerStatus.APPROVED, SourceOriginType.OFFICIAL_DOP_GOV_IN,
                "https://www.indiapost.gov.in/documents/guidelines", PO_GUIDE_SHA256, StalenessFlag.NONE,
                Set.of(), null,
                "What is the limit for Registered Post, VPP and Money Order?",
                "en", ExtractionMethod.PDFBOX_TEXT, LocalDate.of(2019, 9, 15), Set.of(), false, null
        );
        PyqValidationResult res = validator.validateForVerifiedBank(candidate);
        assertThat(res.eligible()).isFalse();
        assertThat(res.detectedRuleChangeTags()).contains(RuleChangeTag.PO_RULES_REG_2024);
        assertThat(res.rejectionCodes()).contains(RejectionCode.ERR_RULE_RECHECK_REQUIRED);
    }

    @Test
    void b2_nullExamDateWithSpoofedRuleEffectiveDateOnPoGuideFailsClosed() {
        VerifiedQuestionCandidate candidate = new VerifiedQuestionCandidate(
                "po guide 1.pdf", "Clause 63", 45, LocalDate.of(2025, 1, 1),
                0.99, CheckerStatus.APPROVED, SourceOriginType.OFFICIAL_DOP_GOV_IN,
                "https://www.indiapost.gov.in/documents/guidelines", PO_GUIDE_SHA256, StalenessFlag.NONE,
                Set.of(), null, "What is the value payable article limit?",
                "en", ExtractionMethod.PDFBOX_TEXT, null, Set.of(), false, null
        );
        PyqValidationResult res = validator.validateForVerifiedBank(candidate);
        assertThat(res.eligible()).isFalse();
        assertThat(res.detectedRuleChangeTags()).contains(RuleChangeTag.PO_RULES_REG_2024);
        assertThat(res.rejectionCodes()).contains(RejectionCode.ERR_RULE_RECHECK_REQUIRED);
    }

    @Test
    void b3_2025ExamWithPreCutoffRuleAndVppMoRegisteredPostFailsClosed() {
        VerifiedQuestionCandidate candidate = new VerifiedQuestionCandidate(
                "cbs2026 Part-I.pdf", "Clause 10", 12, LocalDate.of(2024, 1, 1),
                0.99, CheckerStatus.APPROVED, SourceOriginType.OFFICIAL_DOP_GOV_IN,
                "https://www.indiapost.gov.in/documents/guidelines", VALID_SHA256, StalenessFlag.NONE,
                Set.of(), 10L, "Explain VPP, money order, and registered post handling.",
                "en", ExtractionMethod.PDFBOX_TEXT, LocalDate.of(2025, 6, 1), Set.of(), false, null
        );
        PyqValidationResult res = validator.validateForVerifiedBank(candidate);
        assertThat(res.eligible()).isFalse();
        assertThat(res.detectedRuleChangeTags()).contains(RuleChangeTag.PO_RULES_REG_2024);
        assertThat(res.rejectionCodes()).contains(RejectionCode.ERR_RULE_RECHECK_REQUIRED);
    }

    @Test
    void c1_rejectsFakeSha256ThatDoesNotMatchManifest() {
        VerifiedQuestionCandidate candidate = new VerifiedQuestionCandidate(
                "cbs2026 Part-I.pdf", "12. Nomination", 43, LocalDate.of(2026, 11, 17),
                0.98, CheckerStatus.APPROVED, SourceOriginType.OFFICIAL_DOP_GOV_IN,
                "https://www.indiapost.gov.in/documents/guidelines", "DEADBEEF".repeat(8), StalenessFlag.NONE,
                Set.of(), null, "When does nomination take effect?",
                "en", ExtractionMethod.PDFBOX_TEXT, LocalDate.of(2026, 12, 1), Set.of(), false, null
        );
        PyqValidationResult res = validator.validateForVerifiedBank(candidate);
        assertThat(res.eligible()).isFalse();
        assertThat(res.rejectionCodes()).contains(RejectionCode.ERR_MISSING_CITATION_LOCATOR);
    }

    @Test
    void c2_quarantinesRawBlogUrlEvenWhenOriginClaimsOfficial() {
        RawPyqRecord spoofed = new RawPyqRecord(
                "RAW-C2", SourceOriginType.OFFICIAL_DOP_GOV_IN, "SAPost",
                "https://sapost.blogspot.com/2026/key.html",
                "https://www.indiapost.gov.in/documents/guidelines",
                VALID_SHA256, 2026, LocalDate.of(2026, 11, 20), "en",
                "Sample stem from blog", false, null, false, false,
                "cbs2026 Part-I.pdf", "12. Nomination", 43, LocalDate.of(2026, 11, 17),
                ExtractionMethod.PDFBOX_TEXT, 0.99, StalenessFlag.NONE, Set.of(), Set.of()
        );
        PyqValidationResult res = validator.quarantineRawPyq(spoofed);
        assertThat(res.eligible()).isFalse();
        assertThat(res.resultingStatus()).isEqualTo(CheckerStatus.QUARANTINED);
        assertThat(res.rejectionCodes()).contains(
                RejectionCode.ERR_UNTRUSTED_ORIGIN,
                RejectionCode.ERR_INVALID_OFFICIAL_URL,
                RejectionCode.ERR_EXTERNAL_KEY_LEAK
        );
    }

    @Test
    void c3_rejectsMismatchedOfficialSourceUrlAgainstManifest() {
        VerifiedQuestionCandidate candidate = new VerifiedQuestionCandidate(
                "cbs2026 Part-I.pdf", "12. Nomination", 43, LocalDate.of(2026, 11, 17),
                0.98, CheckerStatus.APPROVED, SourceOriginType.OFFICIAL_DOP_GOV_IN,
                "https://random.gov.in/something-else", VALID_SHA256, StalenessFlag.NONE,
                Set.of(), 47L, "Valid question",
                "en", ExtractionMethod.PDFBOX_TEXT, LocalDate.of(2026, 12, 1), Set.of(), false, null
        );
        PyqValidationResult res = validator.validateForVerifiedBank(candidate);
        assertThat(res.eligible()).isFalse();
        assertThat(res.rejectionCodes()).contains(RejectionCode.ERR_INVALID_OFFICIAL_URL);
    }

    @Test
    void c4_acceptsCheckerStatusVerifiedAlongsideApproved() {
        VerifiedQuestionCandidate candidate = new VerifiedQuestionCandidate(
                "cbs2026 Part-I.pdf", "12. Nomination", 43, LocalDate.of(2026, 11, 17),
                0.98, CheckerStatus.VERIFIED, SourceOriginType.OFFICIAL_DOP_GOV_IN,
                "https://www.indiapost.gov.in/documents/guidelines", VALID_SHA256, StalenessFlag.NONE,
                Set.of(RuleChangeTag.SB_ORDER_RATE_LIMIT), 47L, "When does nomination take effect?",
                "en", ExtractionMethod.PDFBOX_TEXT, LocalDate.of(2026, 12, 1), Set.of(), false, null
        );
        PyqValidationResult res = validator.validateForVerifiedBank(candidate);
        assertThat(res.eligible()).isTrue();
        assertThat(res.resultingStatus()).isEqualTo(CheckerStatus.APPROVED);
    }

    @Test
    void c5_rejectsDocumentWhoseCopyTestFailedInManifest() {
        VerifiedQuestionCandidate candidate = new VerifiedQuestionCandidate(
                "pending-scan.pdf", "Rule 1", 1, LocalDate.of(2026, 10, 1),
                0.99, CheckerStatus.VERIFIED, SourceOriginType.OFFICIAL_DOP_GOV_IN,
                "https://www.indiapost.gov.in/documents/pending-scan.pdf",
                "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA", StalenessFlag.NONE,
                Set.of(), 1L, "Valid question",
                "en", ExtractionMethod.PDFBOX_TEXT, LocalDate.of(2026, 11, 1), Set.of(), false, null
        );
        PyqValidationResult res = validator.validateForVerifiedBank(candidate);
        assertThat(res.eligible()).isFalse();
        assertThat(res.rejectionCodes()).contains(RejectionCode.ERR_PENDING_COPY_TEST);
    }

    @Test
    void c6_rejectsStaleSbOrderAndPliRuleEffectiveDate() {
        VerifiedQuestionCandidate staleSb = new VerifiedQuestionCandidate(
                "cbs2026 Part-I.pdf", "12. Interest", 43, LocalDate.of(2020, 1, 1),
                0.98, CheckerStatus.APPROVED, SourceOriginType.OFFICIAL_DOP_GOV_IN,
                "https://www.indiapost.gov.in/documents/guidelines", VALID_SHA256, StalenessFlag.NONE,
                Set.of(RuleChangeTag.SB_ORDER_RATE_LIMIT), 47L, "What is the PPF interest rate?",
                "en", ExtractionMethod.PDFBOX_TEXT, LocalDate.of(2026, 12, 1), Set.of(), false, null
        );
        assertThat(validator.validateForVerifiedBank(staleSb).rejectionCodes())
                .contains(RejectionCode.ERR_RULE_RECHECK_REQUIRED);

        VerifiedQuestionCandidate stalePli = new VerifiedQuestionCandidate(
                "cbs2026 Part-I.pdf", "12. Bonus", 43, LocalDate.of(2020, 1, 1),
                0.98, CheckerStatus.APPROVED, SourceOriginType.OFFICIAL_DOP_GOV_IN,
                "https://www.indiapost.gov.in/documents/guidelines", VALID_SHA256, StalenessFlag.NONE,
                Set.of(RuleChangeTag.PLI_RPLI_CIRCULAR), 47L, "What is the PLI bonus rate?",
                "en", ExtractionMethod.PDFBOX_TEXT, LocalDate.of(2026, 12, 1), Set.of(), false, null
        );
        assertThat(validator.validateForVerifiedBank(stalePli).rejectionCodes())
                .contains(RejectionCode.ERR_RULE_RECHECK_REQUIRED);
    }

    @Test
    void c7_rejectsPoGuideWithSpoofedRuleEffectiveDateAgainstManifestIssueDate() {
        VerifiedQuestionCandidate candidate = new VerifiedQuestionCandidate(
                "po guide 1.pdf", "Rule 10", 5, LocalDate.of(2025, 1, 1),
                0.99, CheckerStatus.APPROVED, SourceOriginType.OFFICIAL_DOP_GOV_IN,
                "https://www.indiapost.gov.in/documents/guidelines", PO_GUIDE_SHA256, StalenessFlag.NONE,
                Set.of(), null, "General postage rule",
                "en", ExtractionMethod.PDFBOX_TEXT, LocalDate.of(2026, 1, 1), Set.of(), false, null
        );
        PyqValidationResult res = validator.validateForVerifiedBank(candidate);
        assertThat(res.eligible()).isFalse();
        assertThat(res.rejectionCodes()).contains(RejectionCode.ERR_RULE_RECHECK_REQUIRED);
    }

    @Test
    void c8_wordBoundaryMatchingPreventsSapostAndAppliesFalsePositives() {
        Set<RuleChangeTag> sapostTags = PyqIngestionPolicyValidator.detectRuleChangeTags(
                Set.of(), Set.of(), "Referenced sapost.blogspot.com in discussion");
        assertThat(sapostTags).doesNotContain(RuleChangeTag.IT_2_0_APT);

        Set<RuleChangeTag> appliesTags = PyqIngestionPolicyValidator.detectRuleChangeTags(
                Set.of(), Set.of(), "This rule applies to every head post office");
        assertThat(appliesTags).doesNotContain(RuleChangeTag.PLI_RPLI_CIRCULAR);

        Set<RuleChangeTag> realTags = PyqIngestionPolicyValidator.detectRuleChangeTags(
                Set.of(), Set.of(), "Under SAP, PLI, registered post, money order, VPP and value payable rules");
        assertThat(realTags).contains(
                RuleChangeTag.IT_2_0_APT,
                RuleChangeTag.PLI_RPLI_CIRCULAR,
                RuleChangeTag.PO_RULES_REG_2024
        );

        Set<RuleChangeTag> hindiTags = PyqIngestionPolicyValidator.detectRuleChangeTags(
                Set.of(), Set.of(), "पंजीकृत समाचार पत्र और नामांकन ब्याज दर बोनस");
        assertThat(hindiTags).contains(
                RuleChangeTag.PO_RULES_REG_2024,
                RuleChangeTag.SB_ORDER_RATE_LIMIT,
                RuleChangeTag.PLI_RPLI_CIRCULAR
        );
    }

    @Test
    void postOfficeAct2023UsesTitleCommencementDateWhileKeepingPreCutoffBlocked() {
        String actSha = "2201166B121B7132D49C0196B833D7D1467729326EB8388EBDCA9EC299DB0F14";
        String actUrl = "https://egazette.gov.in/WriteReadData/2023/250875.pdf";
        ManifestEntry act2023 = new ManifestEntry(
                "250875.pdf",
                "The Post Office Act, 2023 (43 of 2023, eff. 18-06-2024 via S.O. 2352(E))",
                actUrl,
                LocalDate.of(2023, 12, 24),
                "Act-43-2023",
                actSha,
                "YES",
                "Digital eGazette PDF"
        );
        ManifestEntry poGuideWithNote = new ManifestEntry(
                "po guide 1.pdf",
                "Post Office Guide Part I",
                "https://www.indiapost.gov.in/documents/guidelines",
                LocalDate.of(1985, 7, 1),
                "v1",
                PO_GUIDE_SHA256,
                "YES",
                "Historical edition; replaced by Act 2023 eff. 18-06-2024"
        );
        PyqIngestionPolicyValidator actValidator =
                new PyqIngestionPolicyValidator(new ManifestIndex(List.of(act2023, poGuideWithNote)));

        // Post-cutoff question grounded in Post Office Act, 2023 passes with Gazette issueDate or commencement date
        VerifiedQuestionCandidate section9WithIssueDate = new VerifiedQuestionCandidate(
                act2023.documentTitle(), "Section 9", 3, LocalDate.of(2023, 12, 24),
                1.0, CheckerStatus.VERIFIED, SourceOriginType.OFFICIAL_DOP_GOV_IN, actUrl, actSha,
                StalenessFlag.NONE, Set.of(), null,
                "Under Section 9 of the Post Office Act, 2023, when may detention occur?",
                "en", ExtractionMethod.PDFBOX_TEXT, LocalDate.of(2026, 12, 24), Set.of(), false, null
        );
        assertThat(actValidator.validateForVerifiedBank(section9WithIssueDate).eligible()).isTrue();

        VerifiedQuestionCandidate section9WithEffDate = new VerifiedQuestionCandidate(
                act2023.documentTitle(), "Section 9", 3, LocalDate.of(2024, 6, 18),
                1.0, CheckerStatus.VERIFIED, SourceOriginType.OFFICIAL_DOP_GOV_IN, actUrl, actSha,
                StalenessFlag.NONE, Set.of(), null,
                "Under Section 9 of the Post Office Act, 2023, when may detention occur?",
                "en", ExtractionMethod.PDFBOX_TEXT, LocalDate.of(2026, 12, 24), Set.of(), false, null
        );
        assertThat(actValidator.validateForVerifiedBank(section9WithEffDate).eligible()).isTrue();

        // Pre-cutoff PYQ citing Act 2023 remains blocked for post-Rules-2024 cutoff check
        VerifiedQuestionCandidate preCutoffPyq = new VerifiedQuestionCandidate(
                act2023.documentTitle(), "Section 9", 3, LocalDate.of(2023, 12, 24),
                1.0, CheckerStatus.VERIFIED, SourceOriginType.OFFICIAL_DOP_GOV_IN, actUrl, actSha,
                StalenessFlag.NONE, Set.of(), null,
                "Under Section 9 of the Post Office Act, 2023, when may detention occur?",
                "en", ExtractionMethod.PDFBOX_TEXT, LocalDate.of(2019, 9, 15), Set.of(), false, null
        );
        assertThat(actValidator.validateForVerifiedBank(preCutoffPyq).rejectionCodes())
                .contains(RejectionCode.ERR_RULE_RECHECK_REQUIRED);

        // Rules 2024 topic citing Act 2023 (eff. 2024-06-18 < 2024-12-16) still requires Rules/Regs 2024 cross-check
        VerifiedQuestionCandidate rulesTopicOnAct = new VerifiedQuestionCandidate(
                act2023.documentTitle(), "Section 9", 3, LocalDate.of(2023, 12, 24),
                1.0, CheckerStatus.VERIFIED, SourceOriginType.OFFICIAL_DOP_GOV_IN, actUrl, actSha,
                StalenessFlag.NONE, Set.of(), null,
                "What is the registered post and money order limit under the Post Office Act, 2023?",
                "en", ExtractionMethod.PDFBOX_TEXT, LocalDate.of(2026, 12, 24), Set.of(), false, null
        );
        assertThat(actValidator.validateForVerifiedBank(rulesTopicOnAct).rejectionCodes())
                .contains(RejectionCode.ERR_RULE_RECHECK_REQUIRED);

        // Free-form notes mentioning "eff. 18-06-2024" never promote historical 1985 PO Guide
        VerifiedQuestionCandidate poGuideHistorical = new VerifiedQuestionCandidate(
                "po guide 1.pdf", "Rule 67", 40, LocalDate.of(1985, 7, 1),
                1.0, CheckerStatus.VERIFIED, SourceOriginType.OFFICIAL_DOP_GOV_IN,
                "https://www.indiapost.gov.in/documents/guidelines", PO_GUIDE_SHA256,
                StalenessFlag.NONE, Set.of(), null,
                "Under PO Guide Part I (1985), what is the redirection fee?",
                "en", ExtractionMethod.PDFBOX_TEXT, LocalDate.of(2026, 12, 24), Set.of(), false, null
        );
        assertThat(actValidator.validateForVerifiedBank(poGuideHistorical).rejectionCodes())
                .contains(RejectionCode.ERR_RULE_RECHECK_REQUIRED);
    }

    @Test
    void confirmedGazetteIpgxPassesWhileUnconfirmedIpgxRemainsBlocked() {
        String eighthSha = "07BC7BDC65CD35D0033025AE2E018F8AFFCEE7678D2B19709CB82CBCDFA6F2DC";
        String eighthUrl = "https://egazette.gov.in/WriteReadData/2026/278989.pdf";
        ManifestEntry eighthAmendment = new ManifestEntry(
                "278989.pdf",
                "Post Office (Eighth Amendment) Regulations, 2026 (S.O. 6905(E))",
                eighthUrl,
                LocalDate.of(2026, 12, 21),
                "SO-6905-E-2026",
                eighthSha,
                "YES",
                "Digital bilingual eGazette PDF codifying IPGX Reg. 118A & Schedule III Tables XIII-XIV"
        );
        ManifestEntry cbsNov2026 = new ManifestEntry(
                "cbs2026 Part-I.pdf",
                "POSB CBS Manual, 2026 Part-I",
                "https://www.indiapost.gov.in/documents/guidelines",
                LocalDate.of(2026, 11, 17),
                "2026-Part-I",
                VALID_SHA256,
                "YES",
                "Pre-IPGX Gazette source"
        );
        ManifestEntry pibPressRelease = new ManifestEntry(
                "pib-2345788.pdf",
                "PIB Release on IPGX",
                "https://pib.gov.in/PressReleasePage.aspx?PRID=2345788",
                LocalDate.of(2026, 12, 22),
                "PIB-2345788",
                "BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB",
                "YES",
                "Not egazette.gov.in or indiapost.gov.in"
        );
        ManifestEntry indiaPostOfficial = new ManifestEntry(
                "ipgx-dop-2026.pdf",
                "India Post Global Express Notification",
                "https://www.indiapost.gov.in/documents/ipgx-2026.pdf",
                LocalDate.of(2026, 12, 22),
                "DOP-2026",
                "CCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCCC",
                "YES",
                "Official DoP IPGX notification"
        );
        PyqIngestionPolicyValidator ipgxValidator = new PyqIngestionPolicyValidator(
                new ManifestIndex(List.of(eighthAmendment, cbsNov2026, pibPressRelease, indiaPostOfficial))
        );

        // Confirmed eGazette 278989.pdf IPGX question passes with stalenessFlag NONE
        VerifiedQuestionCandidate confirmedEgazette = new VerifiedQuestionCandidate(
                eighthAmendment.documentTitle(), "Schedule III", 8, LocalDate.of(2026, 12, 21),
                1.0, CheckerStatus.VERIFIED, SourceOriginType.OFFICIAL_DOP_GOV_IN, eighthUrl, eighthSha,
                StalenessFlag.NONE, Set.of(), null,
                "How is liability governed for India Post Global Express (IPGX) shipments under Table XIV?",
                "en", ExtractionMethod.PDFBOX_TEXT, LocalDate.of(2026, 12, 24), Set.of(), false, null
        );
        PyqValidationResult confirmedResult = ipgxValidator.validateForVerifiedBank(confirmedEgazette);
        assertThat(confirmedResult.eligible()).isTrue();
        assertThat(confirmedResult.effectiveStalenessFlag()).isEqualTo(StalenessFlag.NONE);
        assertThat(confirmedResult.rejectionCodes()).isEmpty();

        // Confirmed indiapost.gov.in entry dated >= 2026-12-21 also passes
        VerifiedQuestionCandidate confirmedIndiaPost = new VerifiedQuestionCandidate(
                indiaPostOfficial.fileName(), "Clause 2", 1, LocalDate.of(2026, 12, 22),
                1.0, CheckerStatus.VERIFIED, SourceOriginType.OFFICIAL_DOP_GOV_IN,
                indiaPostOfficial.officialUrl(), indiaPostOfficial.sha256Hash(),
                StalenessFlag.NONE, Set.of(), null,
                "What is India Post Global Express?",
                "en", ExtractionMethod.PDFBOX_TEXT, LocalDate.of(2026, 12, 24), Set.of(), false, null
        );
        assertThat(ipgxValidator.validateForVerifiedBank(confirmedIndiaPost).eligible()).isTrue();

        // Missing human approval still blocks confirmed IPGX
        VerifiedQuestionCandidate unapprovedIpgx = new VerifiedQuestionCandidate(
                eighthAmendment.documentTitle(), "Schedule III", 8, LocalDate.of(2026, 12, 21),
                1.0, CheckerStatus.DRAFT, SourceOriginType.OFFICIAL_DOP_GOV_IN, eighthUrl, eighthSha,
                StalenessFlag.NONE, Set.of(), null,
                "What is India Post Global Express?",
                "en", ExtractionMethod.PDFBOX_TEXT, LocalDate.of(2026, 12, 24), Set.of(), false, null
        );
        assertThat(ipgxValidator.validateForVerifiedBank(unapprovedIpgx).rejectionCodes())
                .contains(RejectionCode.ERR_INCOMPLETE_DUAL_CHECK);

        // Unconfirmed IPGX without official Gazette source stays blocked with ERR_UNCONFIRMED_PRODUCT_RULE
        VerifiedQuestionCandidate unregisteredIpgx = new VerifiedQuestionCandidate(
                "unregistered-ipgx-note.pdf", "Para 1", 1, LocalDate.of(2026, 12, 22),
                1.0, CheckerStatus.VERIFIED, SourceOriginType.OFFICIAL_DOP_GOV_IN,
                eighthUrl, eighthSha, StalenessFlag.NONE, Set.of(), null,
                "What is India Post Global Express (IPGX) tariff?",
                "en", ExtractionMethod.PDFBOX_TEXT, LocalDate.of(2026, 12, 24), Set.of(), false, null
        );
        PyqValidationResult unregisteredResult = ipgxValidator.validateForVerifiedBank(unregisteredIpgx);
        assertThat(unregisteredResult.eligible()).isFalse();
        assertThat(unregisteredResult.effectiveStalenessFlag()).isEqualTo(StalenessFlag.UNCONFIRMED_CIRCULAR);
        assertThat(unregisteredResult.rejectionCodes()).contains(RejectionCode.ERR_UNCONFIRMED_PRODUCT_RULE);

        // IPGX citing an earlier official manual (issue_date < 2026-12-21) stays blocked
        VerifiedQuestionCandidate preGazetteIpgx = new VerifiedQuestionCandidate(
                cbsNov2026.fileName(), "Rule 1", 1, LocalDate.of(2026, 11, 17),
                1.0, CheckerStatus.VERIFIED, SourceOriginType.OFFICIAL_DOP_GOV_IN,
                cbsNov2026.officialUrl(), VALID_SHA256, StalenessFlag.NONE, Set.of(), null,
                "What is the IPGX postage structure?",
                "en", ExtractionMethod.PDFBOX_TEXT, LocalDate.of(2026, 12, 24), Set.of(), false, null
        );
        assertThat(ipgxValidator.validateForVerifiedBank(preGazetteIpgx).rejectionCodes())
                .contains(RejectionCode.ERR_UNCONFIRMED_PRODUCT_RULE);

        // IPGX citing a non-eGazette/non-IndiaPost host (e.g. pib.gov.in) stays blocked
        VerifiedQuestionCandidate pibIpgx = new VerifiedQuestionCandidate(
                pibPressRelease.fileName(), "Release 1", 1, LocalDate.of(2026, 12, 22),
                1.0, CheckerStatus.VERIFIED, SourceOriginType.OFFICIAL_DOP_GOV_IN,
                pibPressRelease.officialUrl(), pibPressRelease.sha256Hash(),
                StalenessFlag.NONE, Set.of(), null,
                "What is India Post Global Express (IPGX)?",
                "en", ExtractionMethod.PDFBOX_TEXT, LocalDate.of(2026, 12, 24), Set.of(), false, null
        );
        assertThat(ipgxValidator.validateForVerifiedBank(pibIpgx).rejectionCodes())
                .contains(RejectionCode.ERR_UNCONFIRMED_PRODUCT_RULE);

        // Non-IPGX unconfirmed product keywords (e.g. DHL) remain blocked even on 278989.pdf
        VerifiedQuestionCandidate dhlOnGazette = new VerifiedQuestionCandidate(
                eighthAmendment.documentTitle(), "Schedule III", 8, LocalDate.of(2026, 12, 21),
                1.0, CheckerStatus.VERIFIED, SourceOriginType.OFFICIAL_DOP_GOV_IN, eighthUrl, eighthSha,
                StalenessFlag.NONE, Set.of(), null,
                "What is the DHL partnership tariff for India Post Global Express?",
                "en", ExtractionMethod.PDFBOX_TEXT, LocalDate.of(2026, 12, 24), Set.of(), false, null
        );
        assertThat(ipgxValidator.validateForVerifiedBank(dhlOnGazette).rejectionCodes())
                .contains(RejectionCode.ERR_UNCONFIRMED_PRODUCT_RULE);
    }
}
