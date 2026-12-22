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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CheckerCsvServiceTest {

    @Mock
    private QuestionRepository questionRepository;

    @Mock
    private QuestionReviewRepository questionReviewRepository;

    private CheckerCsvService csvService;

    @BeforeEach
    void setUp() {
        QuestionVerificationService verificationService =
                new QuestionVerificationService(questionRepository, questionReviewRepository);
        csvService = new CheckerCsvService(questionRepository, verificationService);
    }

    private Question buildHindiDraftQuestion(Long id) {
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
        q.addOption(new QuestionOption(OptionLabel.A, "प्रविष्टि की तारीख से", true, "नियम के अनुसार सही", OptionApprovalStatus.PENDING));
        q.addOption(new QuestionOption(OptionLabel.B, "माह के अंत से", false, "गलत", OptionApprovalStatus.PENDING));
        q.addOption(new QuestionOption(OptionLabel.C, "वित्तीय वर्ष के अंत से", false, "गलत", OptionApprovalStatus.PENDING));
        q.addOption(new QuestionOption(OptionLabel.D, "परिपक्वता के बाद", false, "गलत", OptionApprovalStatus.PENDING));
        return q;
    }

    @Test
    void exportIncludesUtf8BomTemplateHeadersAndHindiText() {
        Question q = buildHindiDraftQuestion(101L);
        String csv = csvService.exportCsv(List.of(q), java.util.Map.of(101L, List.of(46L)), "gemini", "2.5-flash", "v1.0");

        assertThat(csv).startsWith(CheckerCsvService.UTF8_BOM);
        assertThat(csv).contains(String.join(",", CheckerCsvService.TEMPLATE_HEADERS));
        assertThat(csv).contains("नामांकन कब प्रभावी होता है?");
        assertThat(csv).contains("MTS|POSTMAN_MG");
    }

    @Test
    void importRejectsSameCheckerForBothSlots() {
        Question q = buildHindiDraftQuestion(101L);
        when(questionRepository.findById(101L)).thenReturn(Optional.of(q));

        String header = String.join(",", CheckerCsvService.TEMPLATE_HEADERS);
        String row = "101,,MTS,hi,1,stem,a,ra,ca,b,rb,cb,c,rc,cc,d,rd,cd,A,46,gemini,2.5-flash,v1.0,"
                + "checker_one,Rule 12,APPROVED,CHECKER_ONE,Rule 12,APPROVED,,";

        assertThatThrownBy(() -> csvService.importCsv(header + "\n" + row))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("distinct");
    }

    @Test
    void importWithSingleCheckerKeepsDraftAndTwoDistinctCheckersVerifies() {
        Question q = buildHindiDraftQuestion(101L);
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
        String oneCheckerRow = "101,,MTS,hi,1,stem,a,ra,ca,b,rb,cb,c,rc,cc,d,rd,cd,A,46,gemini,2.5-flash,v1.0,"
                + "checker_one,Rule 12,APPROVED,,,,,";
        CsvImportResult res1 = csvService.importCsv(CheckerCsvService.UTF8_BOM + header + "\n" + oneCheckerRow);
        assertThat(res1.draftCount()).isEqualTo(1);
        assertThat(res1.verifiedCount()).isZero();
        assertThat(q.getStatus()).isEqualTo(QuestionStatus.DRAFT);

        reviews.clear();
        String twoCheckerRow = "101,,MTS,hi,1,stem,a,ra,ca,b,rb,cb,c,rc,cc,d,rd,cd,A,46,gemini,2.5-flash,v1.0,"
                + "checker_one,Rule 12,APPROVED,checker_two,Rule 12,APPROVED,,";
        CsvImportResult res2 = csvService.importCsv(header + "\n" + twoCheckerRow);
        assertThat(res2.verifiedCount()).isEqualTo(1);
        assertThat(q.getStatus()).isEqualTo(QuestionStatus.VERIFIED);
    }

    @Test
    void importRejectsQuestionWhenOptionLetterRejectedOrSecondCheckerRejects() {
        Question q = buildHindiDraftQuestion(101L);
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
        String row = "101,,MTS,hi,1,stem,a,ra,ca,b,rb,cb,c,rc,cc,d,rd,cd,A,46,gemini,2.5-flash,v1.0,"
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
