package com.setupsworks.marunthagam.modules.accounting.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.accounting.repository.BankClearanceStore;
import com.setupsworks.marunthagam.modules.accounting.repository.BankClearanceStore.Row;
import com.setupsworks.marunthagam.modules.accounting.service.BooksService.Balance;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.payment.api.ChequeStatusTotals;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The bank dashboard (ACX-08, on /finance/bank-book): each bank ledger's balance in the books and as cleared by the bank, the entries the bank has not passed yet, and where
 * the cheques stand. Reading needs accounting.books.view. A person with accounting.bankclear.manage marks entries as cleared on a day, or takes the mark back; both are
 * audited and neither changes a voucher or a balance. The day is not in the future and not before the entry's own date. Only entries dated up to today count.
 */
@Service
public class BankDashboardService {

    public static final String MANAGE = "accounting.bankclear.manage";
    static final int MARK_MAX = 200;
    static final int PAGE_MAX = 100;
    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");

    @Schema(name = "BankDashboardAccount")
    public record Account(UUID ledgerId, String name, Balance bookBalance, Balance clearedBalance, long unreconciledCount, String unreconciledReceipts, String unreconciledPayments, LocalDate oldestUnreconciled) {
    }

    @Schema(name = "BankDashboardCheques")
    public record Cheques(long issued, String issuedAmount, long issuedCleared, long issuedCancelled, long received, String receivedAmount, long postDated, String postDatedAmount, long receivedCleared) {
    }

    @Schema(name = "BankDashboard")
    public record Dashboard(LocalDate asOn, List<Account> accounts, Balance totalBookBalance, Balance totalClearedBalance, long unreconciledCount, Cheques cheques, int markMax) {
    }

    @Schema(name = "BankEntry")
    public record EntryView(UUID id, UUID voucherId, LocalDate date, String voucherType, String narration, UUID ledgerId, String ledgerName, String receipt, String payment, LocalDate clearedOn) {
    }

    @Schema(name = "BankEntryPage")
    public record Page(List<EntryView> items, int page, int size, long totalItems, int totalPages) {
    }

    private final BankClearanceStore store;
    private final ChequeStatusTotals cheques;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    BankDashboardService(BankClearanceStore store, ChequeStatusTotals cheques, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.cheques = cheques;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Dashboard dashboard() {
        permissions.require(BooksService.VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        LocalDate today = today();
        var rows = store.accounts(tenantId, today);
        var c = cheques.totals(tenantId, today);
        return new Dashboard(today,
                rows.stream().map(a -> new Account(a.ledgerId(), a.name(), balance(a.balance()), balance(a.cleared()), a.waiting(), money(a.waitingIn()), money(a.waitingOut()), a.oldestWaiting())).toList(),
                balance(rows.stream().map(BankClearanceStore.Account::balance).reduce(BigDecimal.ZERO, BigDecimal::add)),
                balance(rows.stream().map(BankClearanceStore.Account::cleared).reduce(BigDecimal.ZERO, BigDecimal::add)),
                rows.stream().mapToLong(BankClearanceStore.Account::waiting).sum(),
                new Cheques(c.issued(), money(c.issuedAmount()), c.issuedCleared(), c.issuedCancelled(), c.received(), money(c.receivedAmount()), c.postDated(), money(c.postDatedAmount()), c.receivedCleared()), MARK_MAX);
    }

    @Transactional(readOnly = true)
    public Page entries(UUID ledgerId, boolean cleared, int page, int size) {
        permissions.require(BooksService.VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        LocalDate today = today();
        int sz = Math.min(Math.max(size, 1), PAGE_MAX);
        long total = store.count(tenantId, today, ledgerId, cleared);
        long offset = (long) page * sz;
        List<EntryView> rows = offset >= total ? List.of() : store.list(tenantId, today, ledgerId, cleared, (int) offset, sz).stream().map(BankDashboardService::view).toList();
        return new Page(rows, page, sz, total, (int) ((total + sz - 1) / sz));
    }

    @Transactional
    public List<EntryView> clear(List<UUID> entryIds, LocalDate clearedOn) {
        UUID tenantId = manage();
        LocalDate today = today();
        if (clearedOn == null) {
            throw bad("ACCOUNTING_CLEARED_ON_REQUIRED", "Enter the day the bank cleared it.", "clearedOn");
        }
        if (clearedOn.isAfter(today)) {
            throw bad("ACCOUNTING_CLEARED_ON_FUTURE", "The cleared date can't be in the future.", "clearedOn");
        }
        List<Row> rows = find(tenantId, today, entryIds);
        if (rows.stream().anyMatch(r -> r.clearedOn() != null)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "ACCOUNTING_ENTRY_ALREADY_CLEARED", "One of these entries is already marked as cleared. Refresh and try again.");
        }
        if (rows.stream().anyMatch(r -> r.date().isAfter(clearedOn))) {
            throw bad("ACCOUNTING_CLEARED_ON_BEFORE_ENTRY", "The bank can't clear an entry before its own date.", "clearedOn");
        }
        store.mark(tenantId, rows.stream().map(Row::entryId).toList(), clearedOn, TenantContext.userId().orElse(null), clock.instant());
        record(rows, "Marked " + rows.size() + " bank entries as cleared on " + clearedOn, Map.of("cleared", false), Map.of("cleared", true, "clearedOn", clearedOn.toString()));
        return find(tenantId, today, entryIds).stream().map(BankDashboardService::view).toList();
    }

    @Transactional
    public List<EntryView> unclear(List<UUID> entryIds) {
        UUID tenantId = manage();
        LocalDate today = today();
        List<Row> rows = find(tenantId, today, entryIds);
        if (rows.stream().anyMatch(r -> r.clearedOn() == null)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "ACCOUNTING_ENTRY_NOT_CLEARED", "One of these entries is not marked as cleared. Refresh and try again.");
        }
        store.unmark(tenantId, rows.stream().map(Row::entryId).toList());
        record(rows, "Took back the cleared mark of " + rows.size() + " bank entries", Map.of("cleared", true), Map.of("cleared", false));
        return find(tenantId, today, entryIds).stream().map(BankDashboardService::view).toList();
    }

    private UUID manage() {
        permissions.require(BooksService.VIEW);
        permissions.require(MANAGE);
        return TenantContext.requireTenantId();
    }

    private List<Row> find(UUID tenantId, LocalDate today, List<UUID> entryIds) {
        Set<UUID> ids = entryIds == null ? Set.of() : new LinkedHashSet<>(entryIds);
        ids.remove(null);
        if (ids.isEmpty() || ids.size() > MARK_MAX) {
            throw bad("ACCOUNTING_BANK_ENTRIES_INVALID", "Choose 1 to " + MARK_MAX + " bank entries.", "entryIds");
        }
        List<Row> rows = store.byIds(tenantId, today, ids);
        if (rows.size() != ids.size()) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "ACCOUNTING_BANK_ENTRY_NOT_FOUND", "One of these bank entries was not found.");
        }
        return rows;
    }

    /** One audit row per bank ledger touched, naming the vouchers. */
    private void record(List<Row> rows, String text, Map<String, Object> before, Map<String, Object> after) {
        rows.stream().collect(java.util.stream.Collectors.groupingBy(Row::ledgerId)).forEach((ledger, of) -> {
            Map<String, Object> to = new java.util.LinkedHashMap<>(after);
            to.put("voucherIds", of.stream().map(r -> r.voucherId().toString()).toList());
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.LEDGER, ledger, text).before(before).after(to));
        });
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(ZONE));
    }

    private static MarunthagamException bad(String code, String message, String field) {
        MarunthagamException e = new MarunthagamException(HttpStatus.BAD_REQUEST, code, message);
        e.setProperty("field", field);
        return e;
    }

    private static EntryView view(Row r) {
        boolean dr = "DR".equals(r.side());
        return new EntryView(r.entryId(), r.voucherId(), r.date(), r.voucherType(), r.narration(), r.ledgerId(), r.ledgerName(), dr ? money(r.amount()) : null, dr ? null : money(r.amount()), r.clearedOn());
    }

    private static Balance balance(BigDecimal signed) {
        return new Balance(money(signed.abs()), signed.signum() == 0 ? null : signed.signum() > 0 ? "DR" : "CR");
    }

    private static String money(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
