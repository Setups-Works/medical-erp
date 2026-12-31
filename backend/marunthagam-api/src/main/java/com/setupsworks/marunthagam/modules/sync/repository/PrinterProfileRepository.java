package com.setupsworks.marunthagam.modules.sync.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sync.domain.PrinterProfile;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

/** Every query names the tenant explicitly; RLS is the safety net (MULTI_TENANCY.md). */
public interface PrinterProfileRepository extends JpaRepository<PrinterProfile, UUID>,
        JpaSpecificationExecutor<PrinterProfile> {

    Optional<PrinterProfile> findByIdAndTenantId(UUID id, UUID tenantId);

    /** Row lock: a profile can't be made inactive while a counter is being pointed at it. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from PrinterProfile p where p.id = :id and p.tenantId = :tenantId")
    Optional<PrinterProfile> lockByIdAndTenantId(UUID id, UUID tenantId);

    List<PrinterProfile> findByTenantId(UUID tenantId);

    boolean existsByTenantIdAndBranchIdAndActiveTrueAndNameIgnoreCase(UUID tenantId, UUID branchId, String name);

    boolean existsByTenantIdAndBranchIdAndActiveTrueAndNameIgnoreCaseAndIdNot(UUID tenantId, UUID branchId,
            String name, UUID id);
}
