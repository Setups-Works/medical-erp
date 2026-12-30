package com.setupsworks.marunthagam.modules.catalog.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.catalog.domain.ScheduleRule;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Recorded schedule rules (CAT-03). Every query names the tenant; row-level security is the safety net behind it. */
public interface ScheduleRuleRepository extends JpaRepository<ScheduleRule, ScheduleRule.Key> {

    List<ScheduleRule> findByTenantId(UUID tenantId);

    /** Locks the row, when there is one, until the transaction ends. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from ScheduleRule r where r.tenantId = :tenantId and r.scheduleCode = :code")
    Optional<ScheduleRule> findForUpdate(@Param("tenantId") UUID tenantId, @Param("code") String code);
}
