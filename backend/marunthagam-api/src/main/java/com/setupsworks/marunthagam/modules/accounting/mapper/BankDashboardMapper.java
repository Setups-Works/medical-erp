package com.setupsworks.marunthagam.modules.accounting.mapper;

import java.math.BigDecimal;
import java.time.LocalDate;

import com.setupsworks.marunthagam.modules.accounting.dto.response.BankDashboardResponse;
import com.setupsworks.marunthagam.modules.accounting.dto.response.BankEntryResponse;
import com.setupsworks.marunthagam.modules.accounting.repository.BankEntryRepository;
import com.setupsworks.marunthagam.modules.accounting.repository.LedgerAccountRepository.MoneyLedger;
import com.setupsworks.marunthagam.modules.payment.api.ChequeStatusTotals;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(uses = AmountText.class)
public interface BankDashboardMapper {

    @Mapping(target = "receipt", expression = "java(AmountText.debit(entry.getSide(), entry.getAmount()))")
    @Mapping(target = "payment", expression = "java(AmountText.credit(entry.getSide(), entry.getAmount()))")
    BankEntryResponse toEntry(BankEntryRepository.Row entry);

    @Mapping(target = "ledgerId", source = "ledger.id")
    @Mapping(target = "bookBalance", source = "book", qualifiedByName = "balance")
    @Mapping(target = "clearedBalance", source = "cleared", qualifiedByName = "balance")
    @Mapping(target = "unreconciledReceipts", source = "waitingIn", qualifiedByName = "twoDecimals")
    @Mapping(target = "unreconciledPayments", source = "waitingOut", qualifiedByName = "twoDecimals")
    BankDashboardResponse.Account toAccount(MoneyLedger ledger, BigDecimal book, BigDecimal cleared,
            long unreconciledCount, BigDecimal waitingIn, BigDecimal waitingOut, LocalDate oldestUnreconciled);

    @Mapping(target = "issuedAmount", qualifiedByName = "twoDecimals")
    @Mapping(target = "receivedAmount", qualifiedByName = "twoDecimals")
    @Mapping(target = "postDatedAmount", qualifiedByName = "twoDecimals")
    BankDashboardResponse.Cheques toCheques(ChequeStatusTotals.Totals totals);
}
