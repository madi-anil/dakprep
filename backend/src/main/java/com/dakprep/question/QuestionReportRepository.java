package com.dakprep.question;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface QuestionReportRepository extends JpaRepository<QuestionReport, Long> {

    List<QuestionReport> findByQuestionIdOrderByCreatedAtDesc(Long questionId);
}
