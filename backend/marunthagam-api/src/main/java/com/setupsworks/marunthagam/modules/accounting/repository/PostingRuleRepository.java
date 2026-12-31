package com.setupsworks.marunthagam.modules.accounting.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.accounting.domain.PostingRule;
import com.setupsworks.marunthagam.modules.accounting.domain.SystemPostingRule;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** The business's own posting rules, and the platform's defaults behind them. */
public interface PostingRuleRepository extends JpaRepository<PostingRule, UUID> {

    Optional<PostingRule> findByTenantIdAndId(UUID tenantId, UUID id);

    List<PostingRule> findByTenantIdOrderByEffectiveFrom(UUID tenantId);

    @Query("select r from SystemPostingRule r order by r.key.effectiveFrom")
    List<SystemPostingRule> findDefaults();

    boolean existsByTenantIdAndEventAndRoleAndEffectiveFrom(UUID tenantId, String event, String role, LocalDate from);

    /**
     * The system ledger code of the rule in force on the day: the latest start not after it, the business's own winning a
     * tie; empty when none applies.
     */
    @Query(nativeQuery = true, value = """
            select code from (
                select ledger_system_code as code, effective_from, 1 as rank from posting_rule
                 where tenant_id = :tenantId and event_code = :event and role_code = :role and effective_from <= :day
                union all
                select ledger_system_code, effective_from, 2 from system_posting_rule
                 where event_code = :event and role_code = :role and effective_from <= :day) r
             order by effective_from desc, rank limit 1""")
    Optional<String> findCodeOn(@Param("tenantId") UUID tenantId, @Param("event") String event,
            @Param("role") String role, @Param("day") LocalDate day);
}
