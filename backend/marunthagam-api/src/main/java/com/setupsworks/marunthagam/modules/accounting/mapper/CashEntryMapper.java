package com.setupsworks.marunthagam.modules.accounting.mapper;

import com.setupsworks.marunthagam.modules.accounting.domain.LedgerAccount;
import com.setupsworks.marunthagam.modules.accounting.dto.response.CashEntryListResponse;
import com.setupsworks.marunthagam.modules.accounting.dto.response.CashEntryResponse;
import com.setupsworks.marunthagam.modules.accounting.repository.CashEntryRepository;
import com.setupsworks.marunthagam.modules.accounting.repository.LedgerAccountRepository.MoneyLedger;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = AmountText.class)
public interface CashEntryMapper {

    @Mapping(target = "paidThrough", source = "money")
    @Mapping(target = "amount", qualifiedByName = "twoDecimals")
    CashEntryResponse toResponse(CashEntryRepository.Row entry);

    CashEntryListResponse.Choice toChoice(LedgerAccount ledger);

    CashEntryListResponse.Choice toChoice(MoneyLedger ledger);
}
