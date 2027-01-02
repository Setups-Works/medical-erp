package com.setupsworks.marunthagam.modules.inventory.repository;

import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.domain.StockTransfer;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StockTransferRepository extends JpaRepository<StockTransfer, UUID> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select x from StockTransfer x where x.tenantId = :tenantId and x.id = :id")
    Optional<StockTransfer> findForUpdate(@Param("tenantId") UUID tenantId, @Param("id") UUID id);
}
