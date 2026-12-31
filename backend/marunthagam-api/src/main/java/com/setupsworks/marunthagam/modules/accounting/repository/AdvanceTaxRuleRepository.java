package com.setupsworks.marunthagam.modules.accounting.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import com.setupsworks.marunthagam.modules.accounting.domain.AdvanceTaxInstalment;
import com.setupsworks.marunthagam.modules.accounting.domain.AdvanceTaxRule;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.repository.Repository;

/** The law's advance-tax rules and dates: reference data, read only. */
public interface AdvanceTaxRuleRepository extends Repository<AdvanceTaxRule, LocalDate> {

    /** The rule in force on a day. */
    Optional<AdvanceTaxRule> findFirstByEffectiveFromLessThanEqualOrderByEffectiveFromDesc(LocalDate day);

    @Query("select min(r.effectiveFrom) from AdvanceTaxRule r")
    LocalDate findFirstDate();

    @Query("""
            select i from AdvanceTaxInstalment i
             where i.key.effectiveFrom = :rule and i.key.scheme = :scheme order by i.key.seq""")
    List<AdvanceTaxInstalment> findInstalments(@Param("rule") LocalDate rule, @Param("scheme") String scheme);
}
