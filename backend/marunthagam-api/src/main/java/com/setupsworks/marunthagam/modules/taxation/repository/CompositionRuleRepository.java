package com.setupsworks.marunthagam.modules.taxation.repository;

import java.time.LocalDate;
import java.util.Optional;

import com.setupsworks.marunthagam.modules.taxation.domain.CompositionRule;

import org.springframework.data.repository.Repository;

/** What a composition company pays and when, the same for every business. */
public interface CompositionRuleRepository extends Repository<CompositionRule, LocalDate> {

    Optional<CompositionRule> findFirstByValidFromLessThanEqualOrderByValidFromDesc(LocalDate day);
}
