package com.dakprep.fact;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface VerifiedFactRepository extends JpaRepository<VerifiedFact, Long> {

    Optional<VerifiedFact> findByRuleCode(String ruleCode);
}
