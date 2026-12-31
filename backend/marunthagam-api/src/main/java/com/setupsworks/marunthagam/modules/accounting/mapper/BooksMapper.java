package com.setupsworks.marunthagam.modules.accounting.mapper;

import java.math.BigDecimal;
import java.util.List;

import com.setupsworks.marunthagam.modules.accounting.domain.LedgerAccount;
import com.setupsworks.marunthagam.modules.accounting.domain.Voucher;
import com.setupsworks.marunthagam.modules.accounting.dto.response.DayBookResponse;
import com.setupsworks.marunthagam.modules.accounting.dto.response.LedgerBookResponse;
import com.setupsworks.marunthagam.modules.accounting.dto.response.LedgerResponse;
import com.setupsworks.marunthagam.modules.accounting.dto.response.MoneyBookResponse;
import com.setupsworks.marunthagam.modules.accounting.dto.response.TrialBalanceResponse;
import com.setupsworks.marunthagam.modules.accounting.dto.response.VoucherResponse;
import com.setupsworks.marunthagam.modules.accounting.repository.LedgerAccountRepository.Balanced;
import com.setupsworks.marunthagam.modules.accounting.repository.VoucherEntryRepository.Line;
import com.setupsworks.marunthagam.modules.accounting.repository.VoucherEntryRepository.Posted;
import com.setupsworks.marunthagam.modules.accounting.repository.VoucherEntryRepository.PostedMoney;

import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

/** Ledgers, vouchers and their entries as the books show them; signed figures are Dr positive. */
@Mapper(uses = AmountText.class, imports = BigDecimal.class)
public interface BooksMapper {

    @Mapping(target = "system", expression = "java(ledger.getSystemCode() != null)")
    @Mapping(target = "supplier", expression = "java(ledger.getPartyId() != null)")
    @Mapping(target = "balance", source = "signed", qualifiedByName = "balance")
    LedgerResponse toLedger(Balanced ledger, BigDecimal signed);

    /** A ledger just added: nothing is on it yet. */
    @Mapping(target = "supplier", constant = "false")
    @Mapping(target = "balance", expression = "java(AmountText.balance(BigDecimal.ZERO))")
    LedgerResponse toNewLedger(LedgerAccount ledger);

    @Mapping(target = "debit", expression = "java(AmountText.debit(entry.getSide(), entry.getAmount()))")
    @Mapping(target = "credit", expression = "java(AmountText.credit(entry.getSide(), entry.getAmount()))")
    @Mapping(target = "running", source = "signed", qualifiedByName = "balance")
    LedgerBookResponse.Entry toEntry(Posted entry, BigDecimal signed);

    @Mapping(target = "receipt", expression = "java(AmountText.debit(entry.getSide(), entry.getAmount()))")
    @Mapping(target = "payment", expression = "java(AmountText.credit(entry.getSide(), entry.getAmount()))")
    @Mapping(target = "counterName", expression = "java(entry.getCounterCount() == 1 ? entry.getCounterName() : null)")
    @Mapping(target = "running", source = "signed", qualifiedByName = "balance")
    MoneyBookResponse.Entry toMoneyEntry(PostedMoney entry, BigDecimal signed);

    @Mapping(target = "total", source = "voucher.total", qualifiedByName = "twoDecimals")
    VoucherResponse toVoucher(Voucher voucher, List<Line> lines);

    @Mapping(target = "debit", expression = "java(AmountText.debit(line.getSide(), line.getAmount()))")
    @Mapping(target = "credit", expression = "java(AmountText.credit(line.getSide(), line.getAmount()))")
    VoucherResponse.Line toLine(Line line);

    @Mapping(target = "total", qualifiedByName = "twoDecimals")
    DayBookResponse.Row toDayRow(Voucher voucher);

    /** Null on the side that has nothing. */
    @Mapping(target = "debit", expression = "java(signed.signum() > 0 ? AmountText.two(signed) : null)")
    @Mapping(target = "credit", expression = "java(signed.signum() < 0 ? AmountText.two(signed.negate()) : null)")
    TrialBalanceResponse.Row toTrialRow(Balanced ledger, BigDecimal signed);
}
