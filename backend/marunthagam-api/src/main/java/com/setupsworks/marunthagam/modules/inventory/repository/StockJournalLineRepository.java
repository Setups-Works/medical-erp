package com.setupsworks.marunthagam.modules.inventory.repository;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.inventory.domain.StockJournalLine;

import org.springframework.data.jpa.repository.JpaRepository;

public interface StockJournalLineRepository extends JpaRepository<StockJournalLine, UUID> {

    List<StockJournalLine> findByTenantIdAndJournalIdOrderBySideDescLineNo(UUID tenantId, UUID journalId);
}
