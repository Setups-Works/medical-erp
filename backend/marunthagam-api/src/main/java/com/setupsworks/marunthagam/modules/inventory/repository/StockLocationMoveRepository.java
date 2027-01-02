package com.setupsworks.marunthagam.modules.inventory.repository;

import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.domain.StockLocationMove;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StockLocationMoveRepository extends JpaRepository<StockLocationMove, UUID> {

    /** The move this person already made with this key. */
    Optional<StockLocationMove> findByTenantIdAndCreatedByAndIdempotencyKey(UUID tenantId, UUID createdBy, String idempotencyKey);

    /** Serialises requests that carry the same key until the transaction ends, so a repeat finds the first one's row. */
    @Query(nativeQuery = true, value = "select 1 from pg_advisory_xact_lock(hashtextextended(:key, 0))")
    Integer lockKey(@Param("key") String key);
}
