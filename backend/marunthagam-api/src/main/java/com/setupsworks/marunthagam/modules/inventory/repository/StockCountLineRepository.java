package com.setupsworks.marunthagam.modules.inventory.repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.domain.StockCountLine;

import org.springframework.data.jpa.repository.JpaRepository;

public interface StockCountLineRepository extends JpaRepository<StockCountLine, UUID> {

    List<StockCountLine> findByTenantIdAndCountId(UUID tenantId, UUID countId);

    List<StockCountLine> findByTenantIdAndCountIdAndIdIn(UUID tenantId, UUID countId, Collection<UUID> ids);
}
