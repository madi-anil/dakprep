package com.dakprep.practice;

import com.dakprep.question.ExamTrack;
import com.dakprep.question.LanguageCode;
import com.dakprep.question.ReadingLevel;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/questions")
public class StudentPracticeController {

    private final StudentPracticeService practiceService;

    public StudentPracticeController(StudentPracticeService practiceService) {
        this.practiceService = practiceService;
    }

    @GetMapping("/practice")
    public List<StudentQuestionDto> practice(
            @RequestParam(required = false) ExamTrack track,
            @RequestParam(required = false) String circle,
            @RequestParam(required = false) String language,
            @RequestParam(required = false) Integer difficultyLevel,
            @RequestParam(required = false) ReadingLevel readingLevel
    ) {
        LanguageCode langCode = (language == null || language.isBlank()) ? null : LanguageCode.fromCode(language.trim());
        return practiceService.listPracticeQuestions(track, circle, langCode, difficultyLevel, readingLevel);
    }

    @PostMapping("/{id}/report")
    public ResponseEntity<ReportQuestionResponse> report(
            @PathVariable Long id,
            @Valid @RequestBody ReportQuestionRequest request
    ) {
        ReportQuestionResponse response = practiceService.reportQuestion(id, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }
}
