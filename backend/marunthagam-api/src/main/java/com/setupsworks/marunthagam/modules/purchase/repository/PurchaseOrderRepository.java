package com.setupsworks.marunthagam.modules.purchase.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseOrder;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Purchase orders. Every query names the tenant; row-level security is the safety net behind it. */
public interface PurchaseOrderRepository
        extends JpaRepository<PurchaseOrder, UUID>, JpaSpecificationExecutor<PurchaseOrder> {

    @EntityGraph(attributePaths = { "branch", "supplier" })
    Optional<PurchaseOrder> findByTenantIdAndId(UUID tenantId, UUID id);

    @EntityGraph(attributePaths = { "branch", "supplier" })
    Optional<PurchaseOrder> findByTenantIdAndIdempotencyKey(UUID tenantId, UUID key);

    /** Locks the row until the transaction ends, so two status changes can't interleave. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from PurchaseOrder o where o.tenantId = :tenantId and o.id = :id")
    Optional<PurchaseOrder> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** One transaction at a time per key, until it ends: a repeated request waits and then finds the first order. */
    @Query(nativeQuery = true, value = "select 1 from pg_advisory_xact_lock(hashtextextended(:key, 0))")
    Integer lock(@Param("key") String key);

    List<PurchaseOrder> findByTenantIdAndIdIn(UUID tenantId, Collection<UUID> ids);

    boolean existsByTenantIdAndIdAndBranchId(UUID tenantId, UUID id, UUID branchId);

    @Override
    @EntityGraph(attributePaths = { "branch", "supplier" })
    Page<PurchaseOrder> findAll(Specification<PurchaseOrder> spec, Pageable pageable);
}
