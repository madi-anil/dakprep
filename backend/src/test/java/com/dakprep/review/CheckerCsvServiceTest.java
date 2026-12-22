package com.dakprep.review;

import com.dakprep.question.ExamTrack;
import com.dakprep.question.LanguageCode;
import com.dakprep.question.OptionApprovalStatus;
import com.dakprep.question.OptionLabel;
import com.dakprep.question.Question;
import com.dakprep.question.QuestionOption;
import com.dakprep.question.QuestionRepository;
import com.dakprep.question.QuestionReview;
import com.dakprep.question.QuestionReviewRepository;
import com.dakprep.question.QuestionStatus;
import com.dakprep.question.QuestionVerificationService;
import com.dakprep.question.ReadingLevel;
import com.dakprep.source.DocumentChunk;
import com.dakprep.source.DocumentChunkRepository;
import com.dakprep.source.SourceDocument;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CheckerCsvServiceTest {

    @Mock
    private QuestionRepository questionRepository;

    @Mock
    private QuestionReviewRepository questionReviewRepository;

    @Mock
    private DocumentChunkRepository documentChunkRepository;

    private CheckerCsvService csvService;

    @BeforeEach
    void setUp() {
        QuestionVerificationService verificationService =
                new QuestionVerificationService(questionRepository, questionReviewRepository);
        csvService = new CheckerCsvService(questionRepository, verificationService, documentChunkRepository);
    }

    private Question buildHindiDraftQuestion(Long id, OptionApprovalStatus optionStatus) {
        Question q = new Question(
                null,
                Set.of(ExamTrack.MTS, ExamTrack.POSTMAN_MG),
                null,
                LanguageCode.HI,
                1,
                ReadingLevel.SIMPLE,
                "नामांकन कब प्रभावी होता है?",
                "POSB CBS Manual, 2026 Part-I",
                "Rule 12",
                43,
                "https://www.indiapost.gov.in/documents/guidelines"
        );
        ReflectionTestUtils.setField(q, "id", id);
        q.addOption(new QuestionOption(OptionLabel.A, "प्रविष्टि की तारीख से", true, "नियम के अनुसार सही", optionStatus));
        q.addOption(new QuestionOption(OptionLabel.B, "माह के अंत से", false, "गलत", optionStatus));
        q.addOption(new QuestionOption(OptionLabel.C, "वित्तीय वर्ष के अंत से", false, "गलत", optionStatus));
        q.addOption(new QuestionOption(OptionLabel.D, "परिपक्वता के बाद", false, "गलत", optionStatus));
        return q;
    }

    @Test
    void exportIncludesUtf8BomTemplateHeadersAndHindiText() {
        Question q = buildHindiDraftQuestion(101L, OptionApprovalStatus.PENDING);
        String csv = csvService.exportCsv(List.of(q), java.util.Map.of(101L, List.of(46L)), "gemini", "3.5-flash-lite", "v1.2");

        assertThat(csv).startsWith(CheckerCsvService.UTF8_BOM);
        assertThat(csv).contains(String.join(",", CheckerCsvService.EXTENDED_TEMPLATE_HEADERS));
        assertThat(csv).contains("नामांकन कब प्रभावी होता है?");
        assertThat(csv).contains("MTS|POSTMAN_MG");
        assertThat(csv).contains(",46,");
        assertThat(csv.trim()).endsWith(",PENDING,PENDING,PENDING,PENDING");
    }

    @Test
    void exportDraftsCsvResolvesCitationChunkIdsFromRepositoryInSingleBatchQuery() {
        Question q1 = buildHindiDraftQuestion(101L, OptionApprovalStatus.PENDING);
        Question q2 = buildHindiDraftQuestion(102L, OptionApprovalStatus.PENDING);
        SourceDocument source = new SourceDocument(
                "cbs2026 Part-I.pdf",
                "POSB CBS Manual, 2026 Part-I",
                "https://www.indiapost.gov.in/documents/guidelines",
                LocalDate.of(2026, 11, 17),
                "2026-Part-I",
                "14291118696898EA338FAE8E2D20F526DCED319AF3E38464CA766314620BD246"
        );
        DocumentChunk otherChunk = new DocumentChunk(source, 45, 43, "Rule 11", "Other clause text", "A".repeat(64));
        ReflectionTestUtils.setField(otherChunk, "id", 46L);
        DocumentChunk matchingChunk = new DocumentChunk(source, 46, 43, "Rule 12. Nomination", "Nomination enters effect...", "B".repeat(64));
        ReflectionTestUtils.setField(matchingChunk, "id", 47L);

        when(questionRepository.findByStatus(QuestionStatus.DRAFT)).thenReturn(List.of(q1, q2));
        when(documentChunkRepository.findActiveBySourceTitlesAndPages(anyCollection(), anyCollection()))
                .thenReturn(List.of(otherChunk, matchingChunk));

        String csv = csvService.exportDraftsCsv(QuestionStatus.DRAFT);
        assertThat(csv).contains(",A,47,");
        verify(documentChunkRepository, times(1)).findActiveBySourceTitlesAndPages(anyCollection(), anyCollection());
    }

    @Test
    void escapeCsvNeutralizesSpreadsheetFormulaInjectionCharacters() {
        assertThat(CheckerCsvService.escapeCsv("=CMD|' /C calc'!A0")).isEqualTo("'=CMD|' /C calc'!A0");
        assertThat(CheckerCsvService.escapeCsv(" =1+1")).isEqualTo("' =1+1");
        assertThat(CheckerCsvService.escapeCsv("  =CMD|' /C calc'!A0")).isEqualTo("'  =CMD|' /C calc'!A0");
        assertThat(CheckerCsvService.escapeCsv("+1+2")).isEqualTo("'+1+2");
        assertThat(CheckerCsvService.escapeCsv("  +1+2")).isEqualTo("'  +1+2");
        assertThat(CheckerCsvService.escapeCsv("-100")).isEqualTo("'-100");
        assertThat(CheckerCsvService.escapeCsv("\t-100")).isEqualTo("'\t-100");
        assertThat(CheckerCsvService.escapeCsv("@SUM(A1:A2)")).isEqualTo("'@SUM(A1:A2)");
        assertThat(CheckerCsvService.escapeCsv(" @SUM(A1:A2)")).isEqualTo("' @SUM(A1:A2)");
        assertThat(CheckerCsvService.escapeCsv("\t=1+1")).isEqualTo("'\t=1+1");
        assertThat(CheckerCsvService.escapeCsv("\r=1+1")).isEqualTo("\"'\r=1+1\"");
        assertThat(CheckerCsvService.escapeCsv("\n=1+1")).isEqualTo("\"'\n=1+1\"");
        assertThat(CheckerCsvService.escapeCsv("\r\n=1+1")).isEqualTo("\"'\r\n=1+1\"");
        assertThat(CheckerCsvService.escapeCsv("normal\n=CMD|' /C calc'!A0"))
                .isEqualTo("\"normal\n'=CMD|' /C calc'!A0\"");
        assertThat(CheckerCsvService.escapeCsv("normal\n  +1+1"))
                .isEqualTo("\"normal\n'  +1+1\"");
        assertThat(CheckerCsvService.escapeCsv("plain, text")).isEqualTo("\"plain, text\"");
        assertThat(CheckerCsvService.escapeCsv("Normal text")).isEqualTo("Normal text");
        assertThat(CheckerCsvService.escapeCsv(null)).isEqualTo("");
    }

    @Test
    void importRejectsSameCheckerForBothSlots() {
        Question q = buildHindiDraftQuestion(101L, OptionApprovalStatus.PENDING);
        when(questionRepository.findById(101L)).thenReturn(Optional.of(q));

        String header = String.join(",", CheckerCsvService.TEMPLATE_HEADERS);
        String row = "101,,MTS,hi,1,stem,a,ra,ca,b,rb,cb,c,rc,cc,d,rd,cd,A,46,gemini,3.5-flash-lite,v1.2,"
                + "checker_one,Rule 12,APPROVED,CHECKER_ONE,Rule 12,APPROVED,,";

        assertThatThrownBy(() -> csvService.importCsv(header + "\n" + row))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("distinct");
    }

    @Test
    void import31ColumnCsvDoesNotBulkApprovePendingOptions() {
        Question q = buildHindiDraftQuestion(101L, OptionApprovalStatus.PENDING);
        List<QuestionReview> reviews = new ArrayList<>();
        when(questionRepository.findById(101L)).thenReturn(Optional.of(q));
        when(questionRepository.save(any(Question.class))).thenAnswer(inv -> inv.getArgument(0));
        when(questionReviewRepository.existsByQuestionIdAndCheckerIdIgnoreCase(any(), anyString())).thenReturn(false);
        when(questionReviewRepository.save(any(QuestionReview.class))).thenAnswer(inv -> {
            QuestionReview r = inv.getArgument(0);
            reviews.add(r);
            return r;
        });
        when(questionReviewRepository.findByQuestionIdOrderByReviewedAtAsc(101L)).thenReturn(reviews);

        String header = String.join(",", CheckerCsvService.TEMPLATE_HEADERS);
        String twoCheckerRow = "101,,MTS,hi,1,stem,a,ra,ca,b,rb,cb,c,rc,cc,d,rd,cd,A,46,gemini,3.5-flash-lite,v1.2,"
                + "checker_one,Rule 12,APPROVED,checker_two,Rule 12,APPROVED,,";
        CsvImportResult res = csvService.importCsv(header + "\n" + twoCheckerRow);

        assertThat(res.draftCount()).isEqualTo(1);
        assertThat(res.verifiedCount()).isZero();
        assertThat(q.getStatus()).isEqualTo(QuestionStatus.DRAFT);
        assertThat(q.getOptions()).allMatch(opt -> opt.getApprovalStatus() == OptionApprovalStatus.PENDING);
        assertThat(res.errors()).hasSize(1);
        assertThat(res.errors().getFirst()).contains("not individually APPROVED");
    }

    @Test
    void importWithSingleCheckerKeepsDraftAndTwoDistinctCheckersWithApprovedOptionsVerifies() {
        Question q = buildHindiDraftQuestion(101L, OptionApprovalStatus.APPROVED);
        List<QuestionReview> reviews = new ArrayList<>();
        when(questionRepository.findById(101L)).thenReturn(Optional.of(q));
        when(questionRepository.save(any(Question.class))).thenAnswer(inv -> inv.getArgument(0));
        when(questionReviewRepository.existsByQuestionIdAndCheckerIdIgnoreCase(any(), anyString()))
                .thenAnswer(inv -> reviews.stream().anyMatch(r -> r.getCheckerId().equalsIgnoreCase(inv.getArgument(1))));
        when(questionReviewRepository.save(any(QuestionReview.class))).thenAnswer(inv -> {
            QuestionReview r = inv.getArgument(0);
            reviews.add(r);
            return r;
        });
        when(questionReviewRepository.findByQuestionIdOrderByReviewedAtAsc(101L)).thenReturn(reviews);

        String header = String.join(",", CheckerCsvService.TEMPLATE_HEADERS);
        String oneCheckerRow = "101,,MTS,hi,1,stem,a,ra,ca,b,rb,cb,c,rc,cc,d,rd,cd,A,46,gemini,3.5-flash-lite,v1.2,"
                + "checker_one,Rule 12,APPROVED,,,,,";
        CsvImportResult res1 = csvService.importCsv(CheckerCsvService.UTF8_BOM + header + "\n" + oneCheckerRow);
        assertThat(res1.draftCount()).isEqualTo(1);
        assertThat(res1.verifiedCount()).isZero();
        assertThat(q.getStatus()).isEqualTo(QuestionStatus.DRAFT);

        reviews.clear();
        String twoCheckerRow = "101,,MTS,hi,1,stem,a,ra,ca,b,rb,cb,c,rc,cc,d,rd,cd,A,46,gemini,3.5-flash-lite,v1.2,"
                + "checker_one,Rule 12,APPROVED,checker_two,Rule 12,APPROVED,,";
        CsvImportResult res2 = csvService.importCsv(header + "\n" + twoCheckerRow);
        assertThat(res2.verifiedCount()).isEqualTo(1);
        assertThat(q.getStatus()).isEqualTo(QuestionStatus.VERIFIED);
    }

    @Test
    void importExtendedCsvWithExplicitOptionApprovalsVerifiesOnlyWhenAllFourApproved() {
        Question q = buildHindiDraftQuestion(101L, OptionApprovalStatus.PENDING);
        List<QuestionReview> reviews = new ArrayList<>();
        when(questionRepository.findById(101L)).thenReturn(Optional.of(q));
        when(questionRepository.save(any(Question.class))).thenAnswer(inv -> inv.getArgument(0));
        when(questionReviewRepository.existsByQuestionIdAndCheckerIdIgnoreCase(any(), anyString())).thenReturn(false);
        when(questionReviewRepository.save(any(QuestionReview.class))).thenAnswer(inv -> {
            QuestionReview r = inv.getArgument(0);
            reviews.add(r);
            return r;
        });
        when(questionReviewRepository.findByQuestionIdOrderByReviewedAtAsc(101L)).thenReturn(reviews);

        String header = String.join(",", CheckerCsvService.EXTENDED_TEMPLATE_HEADERS);
        String row = "101,,MTS,hi,1,stem,a,ra,ca,b,rb,cb,c,rc,cc,d,rd,cd,A,46,gemini,3.5-flash-lite,v1.2,"
                + "checker_one,Rule 12,APPROVED,checker_two,Rule 12,APPROVED,,,APPROVED,APPROVED,APPROVED,APPROVED";
        CsvImportResult res = csvService.importCsv(header + "\n" + row);
        assertThat(res.verifiedCount()).isEqualTo(1);
        assertThat(q.getStatus()).isEqualTo(QuestionStatus.VERIFIED);
        assertThat(q.getOptions()).allMatch(opt -> opt.getApprovalStatus() == OptionApprovalStatus.APPROVED);
    }

    @Test
    void importExtendedCsvNeverApprovesOptionsWithoutCheckerVerdict() {
        Question q = buildHindiDraftQuestion(101L, OptionApprovalStatus.PENDING);
        when(questionRepository.findById(101L)).thenReturn(Optional.of(q));
        when(questionRepository.save(any(Question.class))).thenAnswer(inv -> inv.getArgument(0));

        String header = String.join(",", CheckerCsvService.EXTENDED_TEMPLATE_HEADERS);
        String row = "101,,MTS,hi,1,stem,a,ra,ca,b,rb,cb,c,rc,cc,d,rd,cd,A,46,gemini,3.5-flash-lite,v1.2,"
                + ",,,,,,,,APPROVED,APPROVED,APPROVED,APPROVED";
        CsvImportResult res = csvService.importCsv(header + "\n" + row);

        assertThat(res.verifiedCount()).isZero();
        assertThat(res.draftCount()).isEqualTo(1);
        assertThat(q.getStatus()).isEqualTo(QuestionStatus.DRAFT);
        assertThat(q.getOptions()).allMatch(opt -> opt.getApprovalStatus() == OptionApprovalStatus.PENDING);
        assertThat(res.errors()).hasSize(4);
        assertThat(res.errors().getFirst()).contains("no checker verdict is present");
    }

    @Test
    void exportFillImportRoundTripPromotesDraftToVerified() {
        Question q = buildHindiDraftQuestion(101L, OptionApprovalStatus.PENDING);
        List<QuestionReview> reviews = new ArrayList<>();
        when(questionRepository.findById(101L)).thenReturn(Optional.of(q));
        when(questionRepository.save(any(Question.class))).thenAnswer(inv -> inv.getArgument(0));
        when(questionReviewRepository.existsByQuestionIdAndCheckerIdIgnoreCase(any(), anyString())).thenReturn(false);
        when(questionReviewRepository.save(any(QuestionReview.class))).thenAnswer(inv -> {
            QuestionReview r = inv.getArgument(0);
            reviews.add(r);
            return r;
        });
        when(questionReviewRepository.findByQuestionIdOrderByReviewedAtAsc(101L)).thenReturn(reviews);

        String exported = csvService.exportCsv(List.of(q), java.util.Map.of(101L, List.of(47L)), "gemini", "3.5-flash-lite", "v1.2");
        List<List<String>> parsed = CheckerCsvService.parseRfc4180(exported.substring(1));
        assertThat(parsed).hasSize(2);
        assertThat(parsed.getFirst()).isEqualTo(CheckerCsvService.EXTENDED_TEMPLATE_HEADERS);

        List<String> row = new ArrayList<>(parsed.get(1));
        row.set(CheckerCsvService.EXTENDED_TEMPLATE_HEADERS.indexOf("checker_1_name"), "checker_alpha");
        row.set(CheckerCsvService.EXTENDED_TEMPLATE_HEADERS.indexOf("checker_1_quoted_clause"), "Rule 12");
        row.set(CheckerCsvService.EXTENDED_TEMPLATE_HEADERS.indexOf("checker_1_verdict"), "APPROVED");
        row.set(CheckerCsvService.EXTENDED_TEMPLATE_HEADERS.indexOf("checker_2_name"), "checker_beta");
        row.set(CheckerCsvService.EXTENDED_TEMPLATE_HEADERS.indexOf("checker_2_quoted_clause"), "Rule 12");
        row.set(CheckerCsvService.EXTENDED_TEMPLATE_HEADERS.indexOf("checker_2_verdict"), "APPROVED");
        for (String col : CheckerCsvService.OPTION_APPROVAL_HEADERS) {
            row.set(CheckerCsvService.EXTENDED_TEMPLATE_HEADERS.indexOf(col), "APPROVED");
        }

        String filledCsv = String.join(",", CheckerCsvService.EXTENDED_TEMPLATE_HEADERS) + "\r\n"
                + row.stream().map(CheckerCsvService::escapeCsv).collect(java.util.stream.Collectors.joining(",")) + "\r\n";
        CsvImportResult res = csvService.importCsv(filledCsv);

        assertThat(res.verifiedCount()).isEqualTo(1);
        assertThat(res.errors()).isEmpty();
        assertThat(q.getStatus()).isEqualTo(QuestionStatus.VERIFIED);
        assertThat(q.getOptions()).allMatch(opt -> opt.getApprovalStatus() == OptionApprovalStatus.APPROVED);
    }

    @Test
    void importRejectsQuestionWhenOptionLetterRejectedOrSecondCheckerRejects() {
        Question q = buildHindiDraftQuestion(101L, OptionApprovalStatus.APPROVED);
        List<QuestionReview> reviews = new ArrayList<>();
        when(questionRepository.findById(101L)).thenReturn(Optional.of(q));
        when(questionRepository.save(any(Question.class))).thenAnswer(inv -> inv.getArgument(0));
        when(questionReviewRepository.existsByQuestionIdAndCheckerIdIgnoreCase(any(), anyString())).thenReturn(false);
        when(questionReviewRepository.save(any(QuestionReview.class))).thenAnswer(inv -> {
            QuestionReview r = inv.getArgument(0);
            reviews.add(r);
            return r;
        });
        when(questionReviewRepository.findByQuestionIdOrderByReviewedAtAsc(101L)).thenReturn(reviews);

        String header = String.join(",", CheckerCsvService.TEMPLATE_HEADERS);
        String row = "101,,MTS,hi,1,stem,a,ra,ca,b,rb,cb,c,rc,cc,d,rd,cd,A,46,gemini,3.5-flash-lite,v1.2,"
                + "checker_one,Rule 12,APPROVED,checker_two,Rule 12,APPROVED,C,weak explanation";
        CsvImportResult result = csvService.importCsv(header + "\n" + row);
        assertThat(result.rejectedCount()).isEqualTo(1);
        assertThat(q.getStatus()).isEqualTo(QuestionStatus.REJECTED);
    }

    @Test
    void importRejectsInvalidHeaders() {
        assertThatThrownBy(() -> csvService.importCsv("bad,header\n1,2"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("headers do not match");
    }
}
