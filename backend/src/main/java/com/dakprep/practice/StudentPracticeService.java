package com.dakprep.practice;

import com.dakprep.question.ExamTrack;
import com.dakprep.question.LanguageCode;
import com.dakprep.question.OptionLabel;
import com.dakprep.question.Question;
import com.dakprep.question.QuestionOption;
import com.dakprep.question.QuestionReport;
import com.dakprep.question.QuestionReportRepository;
import com.dakprep.question.QuestionRepository;
import com.dakprep.question.QuestionStatus;
import com.dakprep.question.ReadingLevel;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;
import java.util.NoSuchElementException;

@Service
public class StudentPracticeService {

    private final QuestionRepository questionRepository;
    private final QuestionReportRepository questionReportRepository;

    public StudentPracticeService(
            QuestionRepository questionRepository,
            QuestionReportRepository questionReportRepository
    ) {
        this.questionRepository = questionRepository;
        this.questionReportRepository = questionReportRepository;
    }

    /**
     * Strictly returns VERIFIED questions only.
     * Unverified, DRAFT, REJECTED, and NEEDS_REVERIFICATION questions are never exposed.
     */
    @Transactional(readOnly = true)
    public List<StudentQuestionDto> listPracticeQuestions(
            ExamTrack track,
            String circle,
            LanguageCode language,
            Integer difficultyLevel,
            ReadingLevel readingLevel
    ) {
        if (difficultyLevel != null && (difficultyLevel < 1 || difficultyLevel > 3)) {
            throw new IllegalArgumentException("difficultyLevel must be between 1 and 3");
        }

        String normalizedCircle = (circle == null || circle.isBlank()) ? null : circle.trim();
        return questionRepository.findByStatus(QuestionStatus.VERIFIED).stream()
                .filter(q -> q.getStatus() == QuestionStatus.VERIFIED)
                .filter(q -> track == null || q.getTracks().contains(track))
                .filter(q -> normalizedCircle == null || (q.getCircle() != null && q.getCircle().equalsIgnoreCase(normalizedCircle)))
                .filter(q -> language == null || q.getLanguage() == language)
                .filter(q -> difficultyLevel == null || q.getDifficultyLevel() == difficultyLevel)
                .filter(q -> readingLevel == null || q.getReadingLevel() == readingLevel)
                .map(StudentPracticeService::toStudentDto)
                .toList();
    }

    @Transactional
    public ReportQuestionResponse reportQuestion(Long questionId, ReportQuestionRequest request) {
        Question question = questionRepository.findById(questionId)
                .filter(q -> q.getStatus() == QuestionStatus.VERIFIED)
                .orElseThrow(() -> new NoSuchElementException("Verified question not found: " + questionId));

        QuestionReport saved = questionReportRepository.save(new QuestionReport(
                question,
                request.reporterEmail().trim(),
                request.reason().trim()
        ));
        return new ReportQuestionResponse(
                saved.getId(),
                question.getId(),
                saved.getStatus(),
                saved.getCreatedAt()
        );
    }

    public static StudentQuestionDto toStudentDto(Question q) {
        List<QuestionOption> sortedOptions = q.getOptions().stream()
                .sorted(Comparator.comparing(QuestionOption::getOptionLabel))
                .toList();

        OptionLabel correctOption = sortedOptions.stream()
                .filter(QuestionOption::isCorrect)
                .map(QuestionOption::getOptionLabel)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Verified question lacks a correct option: " + q.getId()));

        List<StudentOptionDto> optionDtos = sortedOptions.stream()
                .map(o -> new StudentOptionDto(o.getOptionLabel(), o.getOptionText(), o.getExplanation()))
                .toList();

        StudentCitationDto citation = new StudentCitationDto(
                q.getCitationDoc(),
                q.getCitationClause(),
                q.getCitationPage(),
                q.getCitationUrl()
        );

        return new StudentQuestionDto(
                q.getId(),
                q.getTracks(),
                q.getCircle(),
                q.getLanguage().getCode(),
                q.getDifficultyLevel(),
                q.getReadingLevel(),
                q.getStem(),
                correctOption,
                optionDtos,
                citation
        );
    }
}
