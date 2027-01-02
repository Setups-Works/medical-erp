package com.setupsworks.marunthagam.modules.inventory.repository;

import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.domain.StockAdjustment;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StockAdjustmentRepository extends JpaRepository<StockAdjustment, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select x from StockAdjustment x where x.tenantId = :tenantId and x.id = :id")
    Optional<StockAdjustment> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** The adjustment this person already made with this key. */
    Optional<StockAdjustment> findByTenantIdAndCreatedByAndIdempotencyKey(UUID tenantId, UUID createdBy, String idempotencyKey);

    /** Serialises requests that carry the same key until the transaction ends, so a repeat finds the first one's row. */
    @Query(nativeQuery = true, value = "select 1 from pg_advisory_xact_lock(hashtextextended(:key, 0))")
    Integer lockKey(@Param("key") String key);
}
