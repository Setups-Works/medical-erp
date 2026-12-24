package com.setupsworks.marunthagam.modules.accounting.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.accounting.repository.CashEntryStore;
import com.setupsworks.marunthagam.modules.accounting.repository.ChartStore;
import com.setupsworks.marunthagam.modules.accounting.repository.VoucherStore;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Expenses and other income (ACC-05, ACX-02): money paid out of, or into, a cash or bank ledger against an expense or
 * income ledger, posted as one voucher. The id comes from the client, so a replay returns the first entry. A posted
 * entry is never changed: it is reversed (AGENTS.md §4.6). Input tax on an expense is not claimed here.
 */
@Service
public class CashEntryService {

    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
    private static final Set<String> TYPES = Set.of("EXPENSE", "INCOME");
    private static final Pattern MONEY = Pattern.compile("^\\d{1,12}(\\.\\d{1,2})?$");
    private static final int LIMIT = 500;

    private final CashEntryStore store;
    private final VoucherStore vouchers;
    private final ChartStore chart;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    CashEntryService(CashEntryStore store, VoucherStore vouchers, ChartStore chart, PermissionChecker permissions,
            AuditRecorder audit, Clock clock) {
        this.store = store;
        this.vouchers = vouchers;
        this.chart = chart;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    public record EntryChoice(UUID id, String name) {
    }

    public record CashEntry(UUID id, LocalDate date, UUID accountId, String account, UUID moneyId, String paidThrough,
            String amount, String narration, boolean reversed) {
    }

    public record CashEntryList(LocalDate from, LocalDate to, List<CashEntry> items, String total, boolean truncated,
            List<EntryChoice> accounts, List<EntryChoice> moneyLedgers) {
    }

    /** Not read-only: a business set up before the chart gets its default ledgers here. */
    @Transactional
    public CashEntryList list(String type, LocalDate from, LocalDate to) {
        permissions.require(BooksService.VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        check(type);
        defaults(tenantId);
        LocalDate end = to == null ? today() : to;
        LocalDate start = from == null ? end.withDayOfMonth(1) : from;
        if (start.isAfter(end)) {
            throw invalid("ACCOUNTING_RANGE_INVALID", "The From date must be on or before the To date.", "from");
        }
        var rows = store.list(tenantId, type, start, end, LIMIT + 1);
        return new CashEntryList(start, end, rows.stream().limit(LIMIT).map(CashEntryService::view).toList(),
                money(store.total(tenantId, type, start, end)), rows.size() > LIMIT,
                store.accounts(tenantId, type).stream().map(c -> new EntryChoice(c.id(), c.name())).toList(),
                store.moneyLedgers(tenantId).stream().map(c -> new EntryChoice(c.id(), c.name())).toList());
    }

    @Transactional
    public CashEntry add(String type, UUID id, LocalDate date, UUID accountId, UUID moneyId, String amountText,
            String narrationText) {
        permissions.require(BooksService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        check(type);
        if (amountText == null || !MONEY.matcher(amountText.trim()).matches()
                || new BigDecimal(amountText.trim()).signum() <= 0) {
            throw invalid("ACCOUNTING_ENTRY_AMOUNT_INVALID", "Enter an amount above zero with up to 2 decimals.", "amount");
        }
        BigDecimal amount = new BigDecimal(amountText.trim());
        if (date == null || date.isAfter(today())) {
            throw invalid("ACCOUNTING_ENTRY_DATE_INVALID", "Enter a date that is not in the future.", "date");
        }
        String narration = narrationText == null || narrationText.isBlank() ? null
                : narrationText.trim().replaceAll("\\s+", " ");
        if (narration != null && narration.length() > 200) {
            throw invalid("ACCOUNTING_ENTRY_NARRATION_INVALID", "Keep the note to 200 characters.", "narration");
        }
        var before = store.find(tenantId, type, id);
        if (before.isPresent()) {
            var r = before.get();
            if (!r.accountId().equals(accountId) || !r.moneyId().equals(moneyId) || !r.date().equals(date)
                    || r.amount().compareTo(amount) != 0) {
                throw new MarunthagamException(HttpStatus.CONFLICT, "ACCOUNTING_ENTRY_ID_REUSED",
                        "This entry was already saved with different details.");
            }
            return view(r);
        }
        defaults(tenantId);
        if (store.accounts(tenantId, type).stream().noneMatch(c -> c.id().equals(accountId))) {
            throw invalid("ACCOUNTING_ENTRY_ACCOUNT_INVALID",
                    "EXPENSE".equals(type) ? "Choose an expense ledger." : "Choose an income ledger.", "accountId");
        }
        if (store.moneyLedgers(tenantId).stream().noneMatch(c -> c.id().equals(moneyId))) {
            throw invalid("ACCOUNTING_ENTRY_MONEY_INVALID", "Choose a cash or bank ledger.", "moneyId");
        }
        boolean expense = "EXPENSE".equals(type);
        vouchers.insert(tenantId, null, type, date, type, id, narration,
                List.of(new VoucherStore.Entry(expense ? accountId : moneyId, "DR", amount),
                        new VoucherStore.Entry(expense ? moneyId : accountId, "CR", amount)),
                TenantContext.userId().orElse(null), clock.instant());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.VOUCHER, id,
                (expense ? "Recorded an expense of " : "Recorded income of ") + money(amount))
                .after(Map.of("date", date.toString(), "amount", money(amount))));
        return store.find(tenantId, type, id).map(CashEntryService::view).orElseThrow();
    }

    /** Posts the opposite voucher, dated today. Reversing twice returns the same reversed entry. */
    @Transactional
    public CashEntry reverse(String type, UUID id) {
        permissions.require(BooksService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        check(type);
        var row = store.find(tenantId, type, id).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "ACCOUNTING_ENTRY_NOT_FOUND", "That entry does not exist."));
        if (row.reversed()) {
            return view(row);
        }
        var original = vouchers.find(tenantId, type, id, type).orElseThrow();
        var opposite = vouchers.entries(tenantId, original.id()).stream()
                .map(e -> new VoucherStore.Entry(e.ledgerId(), "DR".equals(e.side()) ? "CR" : "DR", e.amount()))
                .toList();
        vouchers.insert(tenantId, null, type + "_REVERSAL", today(), type, id, "Reversal", opposite,
                TenantContext.userId().orElse(null), clock.instant());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.VOUCHER, id,
                "Reversed " + type.toLowerCase() + " of " + money(row.amount())));
        return store.find(tenantId, type, id).map(CashEntryService::view).orElseThrow();
    }

    private void defaults(UUID tenantId) {
        if (chart.createDefaults(tenantId, TenantContext.userId().orElse(null), clock.instant()) > 0) {
            audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.LEDGER, tenantId,
                    "Created the default chart of accounts"));
        }
    }

    private static void check(String type) {
        if (!TYPES.contains(type)) {
            throw invalid("ACCOUNTING_ENTRY_TYPE_INVALID", "Choose expense or income.", "type");
        }
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(ZONE));
    }

    private static CashEntry view(CashEntryStore.Row r) {
        return new CashEntry(r.id(), r.date(), r.accountId(), r.account(), r.moneyId(), r.money(), money(r.amount()),
                r.narration(), r.reversed());
    }

    private static String money(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static MarunthagamException invalid(String code, String message, String field) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, code, message).setProperty("field", field);
    }
}
