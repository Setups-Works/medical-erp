package com.setupsworks.marunthagam.modules.inventory.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.domain.StockReconciliationRun;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StockReconciliationRunRepository extends JpaRepository<StockReconciliationRun, UUID> {

    long countByTenantId(UUID tenantId);

    /** Newest first; ties by id (UUIDv7, time-ordered). */
    List<StockReconciliationRun> findByTenantIdOrderByStartedAtDescIdDesc(UUID tenantId, Pageable page);

    Optional<StockReconciliationRun> findFirstByTenantIdOrderByStartedAtDescIdDesc(UUID tenantId);
}
