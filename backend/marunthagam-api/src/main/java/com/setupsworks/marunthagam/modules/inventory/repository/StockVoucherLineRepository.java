package com.setupsworks.marunthagam.modules.inventory.repository;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.domain.StockVoucherLine;

import org.springframework.data.jpa.repository.JpaRepository;

public interface StockVoucherLineRepository extends JpaRepository<StockVoucherLine, UUID> {

    List<StockVoucherLine> findByTenantIdAndVoucherIdOrderByLineNo(UUID tenantId, UUID voucherId);
}
