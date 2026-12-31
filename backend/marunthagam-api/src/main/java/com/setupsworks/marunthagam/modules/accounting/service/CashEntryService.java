package com.setupsworks.marunthagam.modules.accounting.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.money.Decimals;
import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.accounting.dto.request.CashEntryRequest;
import com.setupsworks.marunthagam.modules.accounting.dto.response.CashEntryListResponse;
import com.setupsworks.marunthagam.modules.accounting.dto.response.CashEntryResponse;
import com.setupsworks.marunthagam.modules.accounting.mapper.AmountText;
import com.setupsworks.marunthagam.modules.accounting.mapper.CashEntryMapper;
import com.setupsworks.marunthagam.modules.accounting.repository.CashEntryRepository;
import com.setupsworks.marunthagam.modules.accounting.repository.LedgerAccountRepository;
import com.setupsworks.marunthagam.modules.accounting.repository.LedgerAccountRepository.MoneyLedger;
import com.setupsworks.marunthagam.modules.accounting.service.VoucherBook.Entry;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
/**
 * Expenses and other income (ACC-05, ACX-02): money paid out of, or into, a cash or bank ledger against an expense or
 * income ledger, posted as one voucher. The id comes from the client, so a replay returns the first entry. A posted
 * entry is never changed: it is reversed (AGENTS.md §4.6). Input tax on an expense is not claimed here.
 */
@Service
public class CashEntryService {

    private static final String EXPENSE = "EXPENSE";
    private static final List<String> TYPES = List.of(EXPENSE, "INCOME");
    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
    private static final Pattern MONEY = Pattern.compile("^\\d{1,12}(\\.\\d{1,2})?$");
    private static final int LISTED = 500;

    private final CashEntryRepository entries;
    private final LedgerAccountRepository ledgers;
    private final VoucherBook vouchers;
    private final DefaultChart chart;
    private final CashEntryMapper mapper;
    private final AuditRecorder audit;
    private final Clock clock;

    CashEntryService(CashEntryRepository entries, LedgerAccountRepository ledgers, VoucherBook vouchers,
            DefaultChart chart, CashEntryMapper mapper, AuditRecorder audit, Clock clock) {
        this.entries = entries;
        this.ledgers = ledgers;
        this.vouchers = vouchers;
        this.chart = chart;
        this.mapper = mapper;
        this.audit = audit;
        this.clock = clock;
    }

    /** Not read-only: a business set up before the chart gets its default ledgers here. */
    @Transactional
    public CashEntryListResponse list(String type, LocalDate from, LocalDate to) {
        UUID tenantId = TenantContext.requireTenantId();
        check(type);
        chart.ensure(tenantId);
        BooksPeriod period = BooksPeriod.of(from, to, today());
        List<CashEntryRepository.Row> rows = entries.findPeriod(tenantId, type, side(type), period.from(), period.to(),
                Limit.of(LISTED + 1));
        return new CashEntryListResponse(period.from(), period.to(),
                rows.stream().limit(LISTED).map(mapper::toResponse).toList(),
                AmountText.two(Decimals.orZero(entries.sumPeriod(tenantId, type, period.from(), period.to()))),
                rows.size() > LISTED, ledgers.findOfKind(tenantId, type).stream().map(mapper::toChoice).toList(),
                moneyLedgers(tenantId).stream().map(mapper::toChoice).toList());
    }

    @Transactional
    public CashEntryResponse add(CashEntryRequest r) {
        UUID tenantId = TenantContext.requireTenantId();
        String type = r.type();
        check(type);
        String text = r.amount() == null ? "" : r.amount().trim();
        if (!MONEY.matcher(text).matches() || new BigDecimal(text).signum() <= 0) {
            throw AccountingErrors.invalid("ACCOUNTING_ENTRY_AMOUNT_INVALID",
                    "Enter an amount above zero with up to 2 decimals.", "amount");
        }
        BigDecimal amount = new BigDecimal(text);
        if (r.date() == null || r.date().isAfter(today())) {
            throw AccountingErrors.invalid("ACCOUNTING_ENTRY_DATE_INVALID", "Enter a date that is not in the future.",
                    "date");
        }
        Optional<CashEntryRepository.Row> before = entries.find(tenantId, type, side(type), r.id());
        if (before.isPresent()) {
            return replay(before.get(), r, amount);
        }
        chart.ensure(tenantId);
        boolean expense = EXPENSE.equals(type);
        if (ledgers.findOfKind(tenantId, type).stream().noneMatch(l -> l.getId().equals(r.accountId()))) {
            throw AccountingErrors.invalid("ACCOUNTING_ENTRY_ACCOUNT_INVALID",
                    expense ? "Choose an expense ledger." : "Choose an income ledger.", "accountId");
        }
        if (moneyLedgers(tenantId).stream().noneMatch(l -> l.getId().equals(r.moneyId()))) {
            throw AccountingErrors.invalid("ACCOUNTING_ENTRY_MONEY_INVALID", "Choose a cash or bank ledger.", "moneyId");
        }
        String narration = r.narration() == null || r.narration().isBlank() ? null : SearchText.tidy(r.narration());
        vouchers.insert(tenantId, null, type, r.date(), type, r.id(), narration,
                List.of(new Entry(expense ? r.accountId() : r.moneyId(), "DR", amount),
                        new Entry(expense ? r.moneyId() : r.accountId(), "CR", amount)),
                TenantContext.userId().orElse(null), clock.instant());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.VOUCHER, r.id(),
                (expense ? "Recorded an expense of " : "Recorded income of ") + AmountText.two(amount))
                .after(Map.of("date", r.date().toString(), "amount", AmountText.two(amount))));
        return response(tenantId, type, r.id());
    }

    private CashEntryResponse replay(CashEntryRepository.Row saved, CashEntryRequest r, BigDecimal amount) {
        if (!saved.getAccountId().equals(r.accountId()) || !saved.getMoneyId().equals(r.moneyId())
                || !saved.getDate().equals(r.date()) || saved.getAmount().compareTo(amount) != 0) {
            throw AccountingErrors.conflict("ACCOUNTING_ENTRY_ID_REUSED",
                    "This entry was already saved with different details.");
        }
        return mapper.toResponse(saved);
    }

    /** Posts the opposite voucher, dated today. Reversing twice returns the same reversed entry. */
    @Transactional
    public CashEntryResponse reverse(String type, UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        check(type);
        CashEntryRepository.Row row = entries.find(tenantId, type, side(type), id).orElseThrow(() ->
                AccountingErrors.notFound("ACCOUNTING_ENTRY_NOT_FOUND", "That entry does not exist."));
        if (row.isReversed()) {
            return mapper.toResponse(row);
        }
        vouchers.insert(tenantId, null, type + "_REVERSAL", today(), type, id, "Reversal",
                vouchers.mirror(tenantId, type, id, type).orElseThrow(), TenantContext.userId().orElse(null),
                clock.instant());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.VOUCHER, id,
                "Reversed " + type.toLowerCase(Locale.ROOT) + " of " + AmountText.two(row.getAmount())));
        return response(tenantId, type, id);
    }

    private CashEntryResponse response(UUID tenantId, String type, UUID id) {
        return entries.find(tenantId, type, side(type), id).map(mapper::toResponse).orElseThrow();
    }

    private List<MoneyLedger> moneyLedgers(UUID tenantId) {
        return ledgers.findUnder(tenantId, SystemGroups.MONEY).stream().filter(l -> "ASSET".equals(l.getKind())).toList();
    }

    /** Where the expense or income ledger stands on the voucher. */
    private static String side(String type) {
        return EXPENSE.equals(type) ? "DR" : "CR";
    }

    private static void check(String type) {
        if (!TYPES.contains(type)) {
            throw AccountingErrors.invalid("ACCOUNTING_ENTRY_TYPE_INVALID", "Choose expense or income.", "type");
        }
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(ZONE));
    }
}
