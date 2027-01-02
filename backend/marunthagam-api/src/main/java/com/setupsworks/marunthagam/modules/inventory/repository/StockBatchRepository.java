package com.setupsworks.marunthagam.modules.inventory.repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.domain.StockBatch;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StockBatchRepository extends JpaRepository<StockBatch, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select x from StockBatch x where x.tenantId = :tenantId and x.id = :id")
    Optional<StockBatch> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);

    /** Every row of the same batch (all branches and MRPs), in id order so two people changing it can't deadlock. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select b from StockBatch b
             where b.tenantId = :tenantId and b.itemId = :itemId and b.batchNo = :batchNo and b.expiryDate = :expiry
             order by b.id""")
    List<StockBatch> findSameForUpdate(@Param("tenantId") UUID tenantId, @Param("itemId") UUID itemId, @Param("batchNo") String batchNo,
            @Param("expiry") LocalDate expiry);
}
