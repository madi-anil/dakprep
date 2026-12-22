package com.dakprep.practice;

import com.dakprep.common.GlobalExceptionHandler;
import com.dakprep.question.ExamTrack;
import com.dakprep.question.LanguageCode;
import com.dakprep.question.OptionApprovalStatus;
import com.dakprep.question.OptionLabel;
import com.dakprep.question.Question;
import com.dakprep.question.QuestionOption;
import com.dakprep.question.QuestionReport;
import com.dakprep.question.QuestionReportRepository;
import com.dakprep.question.QuestionRepository;
import com.dakprep.question.QuestionStatus;
import com.dakprep.question.ReadingLevel;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(StudentPracticeController.class)
@Import({StudentPracticeService.class, GlobalExceptionHandler.class})
class StudentPracticeControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private QuestionRepository questionRepository;

    @MockitoBean
    private QuestionReportRepository questionReportRepository;

    private Question makeQuestion(Long id, QuestionStatus status) {
        Question q = new Question(
                null,
                Set.of(ExamTrack.PA_SA, ExamTrack.MTS),
                "Karnataka",
                LanguageCode.EN,
                2,
                ReadingLevel.STANDARD,
                "When does nomination take effect in CBS?",
                "POSB CBS Manual, 2026 Part-I",
                "Rule 12",
                43,
                "https://www.indiapost.gov.in/documents/guidelines"
        );
        ReflectionTestUtils.setField(q, "id", id);
        q.updateStatus(status);
        q.addOption(new QuestionOption(OptionLabel.A, "Date of entry in Finacle CBS", true, "Per manual.", OptionApprovalStatus.APPROVED));
        q.addOption(new QuestionOption(OptionLabel.B, "End of year", false, "Not stated.", OptionApprovalStatus.APPROVED));
        q.addOption(new QuestionOption(OptionLabel.C, "Next week", false, "Not stated.", OptionApprovalStatus.APPROVED));
        q.addOption(new QuestionOption(OptionLabel.D, "After maturity", false, "Incorrect.", OptionApprovalStatus.APPROVED));
        return q;
    }

    @Test
    void practiceEndpointReturnsOnlyVerifiedQuestionsAndNeverLeaksChunkText() throws Exception {
        Question verified = makeQuestion(1L, QuestionStatus.VERIFIED);
        Question draftLeak = makeQuestion(2L, QuestionStatus.DRAFT);
        when(questionRepository.findByStatus(QuestionStatus.VERIFIED)).thenReturn(List.of(verified, draftLeak));

        String json = mockMvc.perform(get("/api/questions/practice"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(1))
                .andExpect(jsonPath("$[0].correctOption").value("A"))
                .andExpect(jsonPath("$[0].citation.documentTitle").value("POSB CBS Manual, 2026 Part-I"))
                .andExpect(jsonPath("$[0].citation.pageNumber").value(43))
                .andExpect(jsonPath("$[0].chunkText").doesNotExist())
                .andExpect(jsonPath("$[0].chunk_text").doesNotExist())
                .andExpect(jsonPath("$[0].content").doesNotExist())
                .andExpect(jsonPath("$[0].retrievedChunkIds").doesNotExist())
                .andReturn().getResponse().getContentAsString();

        assertThat(json).doesNotContain("chunkText", "chunk_text", "retrievedChunkIds", "checker");
    }

    @Test
    void reportEndpointAcceptsVerifiedQuestionAndRejectsUnverifiedWithStructuredError() throws Exception {
        Question verified = makeQuestion(1L, QuestionStatus.VERIFIED);
        Question draft = makeQuestion(2L, QuestionStatus.DRAFT);
        when(questionRepository.findById(1L)).thenReturn(Optional.of(verified));
        when(questionRepository.findById(2L)).thenReturn(Optional.of(draft));
        when(questionReportRepository.save(any(QuestionReport.class))).thenAnswer(inv -> {
            QuestionReport r = inv.getArgument(0);
            ReflectionTestUtils.setField(r, "id", 77L);
            return r;
        });

        mockMvc.perform(post("/api/questions/1/report")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reporterEmail\":\"tester@example.com\",\"reason\":\"Clause typo\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.reportId").value(77))
                .andExpect(jsonPath("$.status").value("OPEN"));

        mockMvc.perform(post("/api/questions/2/report")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reporterEmail\":\"tester@example.com\",\"reason\":\"Wrong answer\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("Not Found"));
    }

    @Test
    void studentDtoRecordDefinesNoRawChunkFields() {
        var names = java.util.Arrays.stream(StudentQuestionDto.class.getRecordComponents())
                .map(java.lang.reflect.RecordComponent::getName)
                .toList();
        assertThat(names).doesNotContain("chunk", "chunkText", "content", "retrievedChunkIds", "checker1", "checker2");
    }
}
