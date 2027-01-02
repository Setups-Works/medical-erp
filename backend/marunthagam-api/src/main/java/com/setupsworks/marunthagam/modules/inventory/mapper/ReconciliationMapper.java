package com.setupsworks.marunthagam.modules.inventory.mapper;

import java.math.BigDecimal;

import com.setupsworks.marunthagam.modules.inventory.domain.StockReconciliationRun;
import com.setupsworks.marunthagam.modules.inventory.dto.response.ReconciliationLineResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.ReconciliationRunResponse;
import com.setupsworks.marunthagam.modules.inventory.repository.ReconciliationQueries.DriftRow;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = DecimalText.class)
public interface ReconciliationMapper {

    @Mapping(target = "balanceQty", source = "row.balanceQty", qualifiedByName = "four")
    @Mapping(target = "ledgerQty", source = "row.ledgerQty", qualifiedByName = "four")
    @Mapping(target = "difference", source = "difference", qualifiedByName = "four")
    ReconciliationLineResponse toLine(DriftRow row, BigDecimal difference);

    ReconciliationRunResponse toRun(StockReconciliationRun run, String requestedByName);
}
