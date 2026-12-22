package com.dakprep.question;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface QuestionRepository extends JpaRepository<Question, Long> {

    List<Question> findByStatus(QuestionStatus status);

    List<Question> findByRuleId(Long ruleId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE Question q
               SET q.status = com.dakprep.question.QuestionStatus.NEEDS_REVERIFICATION,
                   q.updatedAt = :updatedAt
             WHERE q.rule.id = :ruleId
               AND q.status <> com.dakprep.question.QuestionStatus.NEEDS_REVERIFICATION
            """)
    int markNeedsReverificationByRuleId(@Param("ruleId") Long ruleId, @Param("updatedAt") Instant updatedAt);
}
