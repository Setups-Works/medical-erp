package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.sales.repository.CashShiftStore;
import com.setupsworks.marunthagam.modules.sales.repository.CashShiftStore.Header;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Counter closing (POS-14): a shift is one cash-drawer session at a branch counter. Open it with a float; at close count the cash by
 * denomination. Expected cash = float + the cash kept from the bills posted in the shift (bill total less what was paid by UPI, card,
 * wallet or credit) + the cash taken for gift vouchers (less voucher refunds) - the cash refunds paid out (posted credit notes of the branch settled as REFUND in the window). The difference is stored and needs a note when it is not zero. Closing freezes a snapshot (bills, sales, per tender,
 * expected, counted) as the day-end report; an open shift's figures are live. One open shift per branch; denominations come from the
 * {@code cash_denomination} list. Needs sales.shift.view; opening and closing need sales.shift.manage at a branch the person works at. Builder's rules, confidence C.
 */
@Service
public class CashShiftService {

    public static final String VIEW = "sales.shift.view";
    public static final String MANAGE = "sales.shift.manage";
    private static final String DENOMINATIONS = "cash_denomination";
    private static final int NOTE_MAX = 200;
    private static final int COUNT_MAX = 1_000_000;

    @Schema(name = "CashShiftBranch")
    public record BranchOption(UUID id, String name) {
    }

    @Schema(name = "CashShiftDenomination")
    public record Denomination(int value, String label) {
    }

    @Schema(name = "CashShiftOptions")
    public record Options(List<BranchOption> branches, List<Denomination> denominations, int noteMaxLength, boolean canManage) {
    }

    @Schema(name = "CashShiftSummary")
    public record Summary(UUID id, UUID branchId, String branchName, String status, Instant openedAt, Instant closedAt, String openingFloat, String expectedCash, String countedCash, String variance,
            long version) {
    }

    @Schema(name = "CashShiftPage")
    public record Page(List<Summary> items, int page, int size, long totalItems, int totalPages) {
    }

    @Schema(name = "CashShiftTender")
    public record TenderLine(String tender, String label, String amount) {
    }

    @Schema(name = "CashShiftCount")
    public record CountLine(int denomination, int notes, String amount) {
    }

    @Schema(name = "CashShiftReport")
    public record Report(UUID id, UUID branchId, String branchName, String status, Instant openedAt, UUID openedBy, Instant closedAt, UUID closedBy, String openingFloat, int bills, String salesTotal,
            List<TenderLine> tenders, String cashSales, String expectedCash, String countedCash, String variance, String closeNote, List<CountLine> counts, boolean live, long version, String cashRefunds, String voucherCash,
            List<CardMachineLine> cardMachines) {
    }

    /** {@code name} null: card payments with no machine chosen. */
    @Schema(name = "CashShiftCardMachine")
    public record CardMachineLine(String name, String amount) {
    }

    public record CountEntry(Integer denomination, Integer count) {
    }

    private final CashShiftStore store;
    private final LookupLists lookups;
    private final BranchDirectory branches;
    private final BranchAccess branchAccess;
    private final AuditRecorder audit;
    private final PermissionChecker permissions;
    private final Clock clock;

    CashShiftService(CashShiftStore store, LookupLists lookups, BranchDirectory branches, BranchAccess branchAccess, AuditRecorder audit, PermissionChecker permissions, Clock clock) {
        this.store = store;
        this.lookups = lookups;
        this.branches = branches;
        this.branchAccess = branchAccess;
        this.audit = audit;
        this.permissions = permissions;
        this.clock = clock;
    }

    private Set<UUID> mine(UUID tenantId) {
        var all = branches.branches(tenantId).stream().map(BranchDirectory.BranchSummary::id).toList();
        return branchAccess.usable(tenantId, TenantContext.userId().orElse(null), all);
    }

    private List<Denomination> denominations() {
        return lookups.options(DENOMINATIONS).stream().map(o -> new Denomination(Integer.parseInt(o.code()), o.label())).sorted((a, b) -> Integer.compare(b.value(), a.value())).toList();
    }

    @Transactional(readOnly = true)
    public Options options() {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        Set<UUID> mine = mine(tenantId);
        return new Options(branches.open(tenantId).stream().filter(b -> mine.contains(b.id())).map(b -> new BranchOption(b.id(), b.name())).toList(), denominations(), NOTE_MAX, permissions.has(MANAGE));
    }

    @Transactional(readOnly = true)
    public Page list(String status, UUID branchId, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String st = status == null || status.isBlank() || status.equalsIgnoreCase("ALL") ? null : status.trim().toUpperCase(Locale.ROOT);
        if (st != null && !st.equals("OPEN") && !st.equals("CLOSED")) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_SHIFT_STATUS_INVALID", "Status must be OPEN, CLOSED or ALL.");
        }
        Set<UUID> mine = mine(tenantId);
        if (branchId != null && !mine.contains(branchId)) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "SALES_SHIFT_BRANCH_NOT_FOUND", "This branch doesn't exist.");
        }
        var scope = branchId != null ? Set.of(branchId) : mine;
        long total = store.count(tenantId, scope, st);
        long offset = (long) page * size;
        List<Summary> rows = offset >= total ? List.of() : store.page(tenantId, scope, st, (int) offset, size).stream().map(h -> new Summary(h.id(), h.branchId(), h.branchName(), h.status(), h.openedAt(), h.closedAt(),
                money(h.openingFloat()), h.expectedCash() == null ? null : money(h.expectedCash()), h.countedCash() == null ? null : money(h.countedCash()), h.variance() == null ? null : money(h.variance()), h.version())).toList();
        return new Page(rows, page, size, total, (int) ((total + size - 1) / size));
    }

    @Transactional(readOnly = true)
    public Report get(UUID id) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        return report(tenantId, find(tenantId, id, false));
    }

    /** The open shift of a branch with live figures, or null. */
    @Transactional(readOnly = true)
    public Report current(UUID branchId) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        if (branchId == null || !mine(tenantId).contains(branchId)) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "SALES_SHIFT_BRANCH_NOT_FOUND", "This branch doesn't exist.");
        }
        return store.findOpen(tenantId, branchId).map(h -> report(tenantId, h)).orElse(null);
    }

    @Schema(name = "CashShiftTransaction")
    public record TransactionLine(UUID invoiceId, String docNo, Instant postedAt, String customerName, String total, String cash, String paymentLabel) {
    }

    @Schema(name = "CashShiftTransactionPage")
    public record TransactionPage(List<TransactionLine> items, int page, int size, long totalItems, int totalPages) {
    }

    /** The counter transactions of a shift: the bills posted at the branch while it was open (live for an open shift), newest first. */
    @Transactional(readOnly = true)
    public TransactionPage transactions(UUID id, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        Header h = find(tenantId, id, false);
        Instant to = h.closedAt();
        long total = store.transactionCount(tenantId, h.branchId(), h.openedAt(), to);
        long offset = (long) page * size;
        List<TransactionLine> rows = offset >= total ? List.of() : store.transactions(tenantId, h.branchId(), h.openedAt(), to, (int) offset, size).stream()
                .map(t -> new TransactionLine(t.id(), t.docNo(), t.postedAt(), t.customerName(), money(t.total()), money(t.cash()), t.paymentLabel())).toList();
        return new TransactionPage(rows, page, size, total, (int) ((total + size - 1) / size));
    }

    @Transactional
    public Report open(UUID branchId, String floatText, UUID idempotencyKey) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        if (idempotencyKey != null) {
            Header earlier = store.findByKey(tenantId, idempotencyKey).orElse(null);
            if (earlier != null) {
                return report(tenantId, earlier);
            }
        }
        Set<UUID> mine = mine(tenantId);
        UUID branch = branchId == null && mine.size() == 1 ? mine.iterator().next() : branchId;
        if (branch == null || !mine.contains(branch)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_SHIFT_BRANCH_INVALID", "Choose one of the branches you work at.").setProperty("field", "branchId");
        }
        BigDecimal openingFloat = amount(floatText);
        if (store.findOpen(tenantId, branch).isPresent()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "SALES_SHIFT_ALREADY_OPEN", "This counter already has an open shift. Close it first.");
        }
        UUID id;
        try {
            id = store.insert(tenantId, branch, userId, openingFloat, idempotencyKey, clock.instant());
        } catch (DuplicateKeyException e) {
            Header earlier = idempotencyKey == null ? null : store.findByKey(tenantId, idempotencyKey).orElse(null);
            if (earlier != null) {
                return report(tenantId, earlier);
            }
            throw new MarunthagamException(HttpStatus.CONFLICT, "SALES_SHIFT_ALREADY_OPEN", "This counter already has an open shift. Close it first.");
        }
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.CASH_SHIFT, id, "Opened a counter shift with a float of " + money(openingFloat)));
        return report(tenantId, find(tenantId, id, false));
    }

    @Transactional
    public Report close(UUID id, List<CountEntry> entries, String noteText, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Header h = find(tenantId, id, true);
        if (!"OPEN".equals(h.status())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "SALES_SHIFT_NOT_OPEN", "This shift is already closed.");
        }
        if (Versions.fromIfMatch(ifMatch) != h.version()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
        }
        Set<Integer> allowed = new HashSet<>();
        denominations().forEach(d -> allowed.add(d.value()));
        Set<Integer> seen = new HashSet<>();
        List<CashShiftStore.Count> counts = new ArrayList<>();
        BigDecimal counted = BigDecimal.ZERO;
        for (int i = 0; entries != null && i < entries.size(); i++) {
            CountEntry e = entries.get(i);
            String at = "counts[" + i + "].";
            if (e.denomination() == null || !allowed.contains(e.denomination())) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_SHIFT_DENOMINATION_INVALID", "Choose a denomination from the list.").setProperty("field", at + "denomination");
            }
            if (!seen.add(e.denomination())) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_SHIFT_DENOMINATION_DUPLICATE", "Count each denomination once.").setProperty("field", at + "denomination");
            }
            if (e.count() == null || e.count() < 0 || e.count() > COUNT_MAX) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_SHIFT_COUNT_INVALID", "Enter a whole number of notes or coins, 0 or more.").setProperty("field", at + "count");
            }
            BigDecimal amount = BigDecimal.valueOf(e.denomination()).multiply(BigDecimal.valueOf(e.count())).setScale(4, RoundingMode.UNNECESSARY);
            counted = counted.add(amount);
            counts.add(new CashShiftStore.Count(e.denomination(), e.count(), amount));
        }
        Instant now = clock.instant();
        CashShiftStore.Live live = store.live(tenantId, h.branchId(), h.openedAt(), now);
        BigDecimal expected = h.openingFloat().add(live.cash());
        BigDecimal variance = counted.subtract(expected);
        String note = noteText == null || noteText.isBlank() ? null : noteText.trim().replaceAll("\\s+", " ");
        if (note != null && (note.length() < 3 || note.length() > NOTE_MAX || note.chars().anyMatch(Character::isISOControl))) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_SHIFT_NOTE_INVALID", "Write a note of 3 to " + NOTE_MAX + " characters, on one line.").setProperty("field", "note");
        }
        if (variance.signum() != 0 && note == null) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_SHIFT_VARIANCE_NOTE_REQUIRED",
                    "The cash is " + money(variance.abs()) + (variance.signum() < 0 ? " short" : " over") + ". Write a note to explain it.").setProperty("field", "note");
        }
        store.close(tenantId, id, TenantContext.userId().orElse(null), now, live, expected, counted, note, counts);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.CASH_SHIFT, id, "Closed a counter shift: expected " + money(expected) + ", counted " + money(counted) + (variance.signum() == 0 ? "" : ", difference " + money(variance))));
        return report(tenantId, find(tenantId, id, false));
    }

    // ------------------------------------------------------------------ helpers

    private Header find(UUID tenantId, UUID id, boolean forUpdate) {
        Header h = store.find(tenantId, id, forUpdate).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "SALES_SHIFT_NOT_FOUND", "This shift doesn't exist."));
        if (!mine(tenantId).contains(h.branchId())) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "SALES_SHIFT_NOT_FOUND", "This shift doesn't exist.");
        }
        return h;
    }

    private Report report(UUID tenantId, Header h) {
        boolean live = "OPEN".equals(h.status());
        Map<String, BigDecimal> tenders;
        int bills;
        BigDecimal sales;
        BigDecimal expected;
        BigDecimal refunds;
        BigDecimal vouchers;
        if (live) {
            CashShiftStore.Live l = store.live(tenantId, h.branchId(), h.openedAt(), null);
            tenders = l.tenders();
            bills = l.bills();
            sales = l.salesTotal();
            expected = h.openingFloat().add(l.cash());
            refunds = l.refunds();
            vouchers = l.voucherCash();
        } else {
            tenders = store.tenders(tenantId, h.id());
            bills = h.billsCount() == null ? 0 : h.billsCount();
            sales = h.salesTotal();
            expected = h.expectedCash();
            refunds = h.cashRefunds();
            vouchers = h.voucherCash();
        }
        Map<String, String> labels = new LinkedHashMap<>();
        lookups.options("pos_tender").forEach(o -> labels.put(o.code(), o.label()));
        List<TenderLine> lines = tenders.entrySet().stream().map(e -> new TenderLine(e.getKey(), labels.getOrDefault(e.getKey(), e.getKey()), money(e.getValue()))).toList();
        List<CountLine> counts = store.counts(tenantId, h.id()).stream().map(c -> new CountLine(c.denomination(), c.notes(), money(c.amount()))).toList();
        return new Report(h.id(), h.branchId(), h.branchName(), h.status(), h.openedAt(), h.openedBy(), h.closedAt(), h.closedBy(), money(h.openingFloat()), bills, money(sales), lines, money(tenders.getOrDefault("CASH", BigDecimal.ZERO)),
                money(expected), h.countedCash() == null ? null : money(h.countedCash()), h.variance() == null ? null : money(h.variance()), h.closeNote(), counts, live, h.version(), money(refunds), money(vouchers),
                store.cardMachines(tenantId, h.branchId(), h.openedAt(), h.closedAt()).stream().map(m -> new CardMachineLine(m.getKey(), money(m.getValue()))).toList());
    }

    private static BigDecimal amount(String text) {
        BigDecimal v;
        try {
            v = new BigDecimal(text == null ? "" : text.trim());
        } catch (NumberFormatException e) {
            v = null;
        }
        if (v == null || v.signum() < 0 || v.scale() > 2 || v.compareTo(new BigDecimal("99999999")) > 0) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_SHIFT_FLOAT_INVALID", "Enter the opening cash, 0 or more, with up to 2 decimals.").setProperty("field", "openingFloat");
        }
        return v.setScale(4, RoundingMode.UNNECESSARY);
    }

    private static String money(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
