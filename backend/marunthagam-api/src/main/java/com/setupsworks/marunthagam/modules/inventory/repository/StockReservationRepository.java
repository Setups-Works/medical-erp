package com.setupsworks.marunthagam.modules.inventory.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.domain.StockReservation;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StockReservationRepository extends JpaRepository<StockReservation, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select x from StockReservation x where x.tenantId = :tenantId and x.id = :id")
    Optional<StockReservation> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** What the document still claims. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select r from StockReservation r
             where r.tenantId = :tenantId and r.sourceType = :sourceType and r.sourceId = :sourceId and r.status = 'ACTIVE'
             order by r.id""")
    List<StockReservation> findActiveForUpdate(@Param("tenantId") UUID tenantId, @Param("sourceType") String sourceType,
            @Param("sourceId") UUID sourceId);
    Optional<StockReservation> findByTenantIdAndIdempotencyKey(UUID tenantId, UUID idempotencyKey);

    /** Serialises requests that carry the same key until the transaction ends, so a repeat finds the first one's row. */
    @Query(nativeQuery = true, value = "select 1 from pg_advisory_xact_lock(hashtextextended(:key, 0))")
    Integer lockKey(@Param("key") String key);
}
