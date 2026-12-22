package com.dakprep.question;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface QuestionReviewRepository extends JpaRepository<QuestionReview, Long> {

    List<QuestionReview> findByQuestionIdOrderByReviewedAtAsc(Long questionId);

    boolean existsByQuestionIdAndCheckerIdIgnoreCase(Long questionId, String checkerId);
}
