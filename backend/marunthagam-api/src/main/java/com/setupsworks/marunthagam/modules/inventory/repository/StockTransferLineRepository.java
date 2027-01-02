package com.setupsworks.marunthagam.modules.inventory.repository;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.domain.StockTransferLine;

import org.springframework.data.jpa.repository.JpaRepository;

public interface StockTransferLineRepository extends JpaRepository<StockTransferLine, UUID> {

    List<StockTransferLine> findByTenantIdAndTransferIdOrderByLineNo(UUID tenantId, UUID transferId);
}
