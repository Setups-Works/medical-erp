package com.setupsworks.marunthagam.modules.accounting.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.money.Decimals;
import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.modules.accounting.domain.Voucher;
import com.setupsworks.marunthagam.modules.accounting.dto.response.DayBookResponse;
import com.setupsworks.marunthagam.modules.accounting.dto.response.MoneyBookResponse;
import com.setupsworks.marunthagam.modules.accounting.mapper.AmountText;
import com.setupsworks.marunthagam.modules.accounting.mapper.BooksMapper;
import com.setupsworks.marunthagam.modules.accounting.repository.LedgerAccountRepository;
import com.setupsworks.marunthagam.modules.accounting.repository.LedgerAccountRepository.MoneyLedger;
import com.setupsworks.marunthagam.modules.accounting.repository.VoucherEntryRepository;
import com.setupsworks.marunthagam.modules.accounting.repository.VoucherEntryRepository.PostedMoney;
import com.setupsworks.marunthagam.modules.accounting.repository.VoucherRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The cash book, the bank book and the day book (ACC-06). The cash book is every ledger under the Cash-in-hand group, the bank book every ledger under Bank accounts
 * (found by the group's system code, never by name): the opening, each receipt (Dr) and payment (Cr) in date order with a running balance, and the closing. The day
 * book is every voucher in a period, newest last, filterable by voucher type. A ledger statement is the general ledger of one ledger (ACX-13).
 * Periods: From not after To, at most ten years; the cash and bank book show up to 2000 entries and say when more were left out.
 */
@Service
public class BooksReportService {

    private static final Limit ENTRIES = Limit.of(2000);
    private static final Pattern TYPE = Pattern.compile("^[A-Z][A-Z_]{0,29}$");
    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");

    private final LedgerAccountRepository ledgers;
    private final VoucherRepository vouchers;
    private final VoucherEntryRepository entries;
    private final BooksMapper mapper;
    private final Clock clock;

    BooksReportService(LedgerAccountRepository ledgers, VoucherRepository vouchers, VoucherEntryRepository entries,
            BooksMapper mapper, Clock clock) {
        this.ledgers = ledgers;
        this.vouchers = vouchers;
        this.entries = entries;
        this.mapper = mapper;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public MoneyBookResponse cashBook(LocalDate from, LocalDate to) {
        return moneyBook("CASH", SystemGroups.CASH, from, to);
    }

    @Transactional(readOnly = true)
    public MoneyBookResponse bankBook(LocalDate from, LocalDate to) {
        return moneyBook("BANK", SystemGroups.BANK, from, to);
    }

    private MoneyBookResponse moneyBook(String kind, String group, LocalDate from, LocalDate to) {
        UUID tenantId = TenantContext.requireTenantId();
        BooksPeriod period = BooksPeriod.upToTenYears(from, to, today());
        List<MoneyLedger> money = ledgers.findUnder(tenantId, Set.of(group));
        List<UUID> ids = money.stream().map(MoneyLedger::getId).toList();
        BigDecimal opening = Decimals.sum(money.stream().map(MoneyLedger::getOpening).toList())
                .add(Decimals.orZero(entries.sumBefore(tenantId, ids, period.from())));
        BigDecimal running = opening;
        BigDecimal receipts = BigDecimal.ZERO;
        BigDecimal payments = BigDecimal.ZERO;
        List<MoneyBookResponse.Entry> out = new ArrayList<>();
        for (PostedMoney e : entries.findOfLedgers(tenantId, ids, period.from(), period.to(), ENTRIES)) {
            if ("DR".equals(e.getSide())) {
                receipts = receipts.add(e.getAmount());
                running = running.add(e.getAmount());
            } else {
                payments = payments.add(e.getAmount());
                running = running.subtract(e.getAmount());
            }
            out.add(mapper.toMoneyEntry(e, running));
        }
        return new MoneyBookResponse(kind, period.from(), period.to(), money.stream().map(MoneyLedger::getName).toList(),
                AmountText.balance(opening), out, AmountText.two(receipts), AmountText.two(payments),
                AmountText.balance(running), out.size() >= ENTRIES.max());
    }

    @Transactional(readOnly = true)
    public DayBookResponse dayBook(LocalDate from, LocalDate to, String type, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        BooksPeriod period = BooksPeriod.upToTenYears(from, to, today());
        String only = type == null ? "" : type.trim().toUpperCase(Locale.ROOT);
        if (!only.isEmpty() && !TYPE.matcher(only).matches()) {
            throw AccountingErrors.invalid("ACCOUNTING_VOUCHER_TYPE_INVALID", "Choose a voucher type from the list.");
        }
        Page<Voucher> found = vouchers.findPeriod(tenantId, period.from(), period.to(), only, Paging.at(page, size));
        return new DayBookResponse(period.from(), period.to(), found.map(mapper::toDayRow).getContent(),
                vouchers.findTypes(tenantId),
                AmountText.two(Decimals.orZero(vouchers.sumPeriod(tenantId, period.from(), period.to(), only))), page, size,
                found.getTotalElements(), found.getTotalPages());
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(ZONE));
    }
}
