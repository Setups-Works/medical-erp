package com.setupsworks.marunthagam.modules.sync.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sync.domain.Counter;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

/** Every query names the tenant explicitly; RLS is the safety net (MULTI_TENANCY.md). */
public interface CounterRepository extends JpaRepository<Counter, UUID>, JpaSpecificationExecutor<Counter> {

    Optional<Counter> findByIdAndTenantId(UUID id, UUID tenantId);

    /** Row lock: a counter can't be made inactive while a device is being assigned to it. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Counter c where c.id = :id and c.tenantId = :tenantId")
    Optional<Counter> lockByIdAndTenantId(UUID id, UUID tenantId);

    List<Counter> findByTenantId(UUID tenantId);

    boolean existsByTenantIdAndPrinterProfileIdAndActiveTrue(UUID tenantId, UUID printerProfileId);

    boolean existsByTenantIdAndBranchIdAndActiveTrueAndNameIgnoreCase(UUID tenantId, UUID branchId, String name);

    boolean existsByTenantIdAndBranchIdAndActiveTrueAndNameIgnoreCaseAndIdNot(UUID tenantId, UUID branchId,
            String name, UUID id);
}
