package com.setupsworks.marunthagam.modules.purchase.repository;

import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.domain.GoodsReceipt;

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

/** Goods received notes. Every query names the tenant; row-level security is the safety net behind it. */
public interface GoodsReceiptRepository
        extends JpaRepository<GoodsReceipt, UUID>, JpaSpecificationExecutor<GoodsReceipt> {

    @EntityGraph(attributePaths = { "branch", "supplier" })
    Optional<GoodsReceipt> findByTenantIdAndId(UUID tenantId, UUID id);

    @EntityGraph(attributePaths = { "branch", "supplier" })
    Optional<GoodsReceipt> findByTenantIdAndIdempotencyKey(UUID tenantId, UUID key);

    /** Locks the row until the transaction ends, so two status changes can't interleave. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select g from GoodsReceipt g where g.tenantId = :tenantId and g.id = :id")
    Optional<GoodsReceipt> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** One transaction at a time per key, until it ends: a repeated request waits and then finds the first note. */
    @Query(nativeQuery = true, value = "select 1 from pg_advisory_xact_lock(hashtextextended(:key, 0))")
    Integer lock(@Param("key") String key);

    @Override
    @EntityGraph(attributePaths = { "branch", "supplier" })
    Page<GoodsReceipt> findAll(Specification<GoodsReceipt> spec, Pageable pageable);
}
