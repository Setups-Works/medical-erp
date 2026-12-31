package com.setupsworks.marunthagam.modules.accounting.mapper;

import com.setupsworks.marunthagam.modules.accounting.domain.LedgerAccount;
import com.setupsworks.marunthagam.modules.accounting.domain.LedgerGroup;
import com.setupsworks.marunthagam.modules.accounting.dto.response.ChartLedgerResponse;
import com.setupsworks.marunthagam.modules.accounting.dto.response.LedgerGroupResponse;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = AmountText.class)
public interface ChartMapper {

    LedgerGroupResponse toResponse(LedgerGroup group, int partyLedgers);

    @Mapping(target = "openingAmount", source = "openingBalance", qualifiedByName = "twoDecimals")
    ChartLedgerResponse toResponse(LedgerAccount ledger);
}
