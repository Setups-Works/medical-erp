package com.setupsworks.marunthagam.modules.inventory.repository;

import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.domain.StockVoucher;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StockVoucherRepository extends JpaRepository<StockVoucher, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select x from StockVoucher x where x.tenantId = :tenantId and x.id = :id")
    Optional<StockVoucher> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    Optional<StockVoucher> findByTenantIdAndIdempotencyKey(UUID tenantId, UUID idempotencyKey);

    /** Serialises requests that carry the same key until the transaction ends, so a repeat finds the first one's row. */
    @Query(nativeQuery = true, value = "select 1 from pg_advisory_xact_lock(hashtextextended(:key, 0))")
    Integer lockKey(@Param("key") String key);
}
