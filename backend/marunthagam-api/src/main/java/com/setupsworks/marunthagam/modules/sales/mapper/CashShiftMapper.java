package com.setupsworks.marunthagam.modules.sales.mapper;

import com.setupsworks.marunthagam.modules.sales.domain.CashShift;
import com.setupsworks.marunthagam.modules.sales.domain.CashShiftCount;
import com.setupsworks.marunthagam.modules.sales.dto.response.CashShiftCardMachineResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.CashShiftCountResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.CashShiftSummaryResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.CashShiftTransactionResponse;
import com.setupsworks.marunthagam.modules.sales.repository.CashShiftRepository.NamedAmount;
import com.setupsworks.marunthagam.modules.sales.repository.CashShiftRepository.Transaction;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = SalesText.class)
public interface CashShiftMapper {

    @Mapping(target = "openingFloat", source = "openingFloat", qualifiedByName = "amount")
    @Mapping(target = "expectedCash", source = "expectedCash", qualifiedByName = "amount")
    @Mapping(target = "countedCash", source = "countedCash", qualifiedByName = "amount")
    @Mapping(target = "variance", source = "variance", qualifiedByName = "amount")
    CashShiftSummaryResponse toSummary(CashShift shift);

    @Mapping(target = "amount", source = "amount", qualifiedByName = "amount")
    CashShiftCountResponse toCount(CashShiftCount count);

    @Mapping(target = "amount", source = "amount", qualifiedByName = "amount")
    CashShiftCardMachineResponse toCardMachine(NamedAmount machine);

    @Mapping(target = "total", source = "total", qualifiedByName = "amount")
    @Mapping(target = "cash", source = "cash", qualifiedByName = "amount")
    CashShiftTransactionResponse toTransaction(Transaction t);
}
