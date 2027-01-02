package com.setupsworks.marunthagam.modules.inventory.repository;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.domain.StockAdjustmentLine;

import org.springframework.data.jpa.repository.JpaRepository;

public interface StockAdjustmentLineRepository extends JpaRepository<StockAdjustmentLine, UUID> {

    List<StockAdjustmentLine> findByTenantIdAndAdjustmentIdOrderByLineNo(UUID tenantId, UUID adjustmentId);
}
