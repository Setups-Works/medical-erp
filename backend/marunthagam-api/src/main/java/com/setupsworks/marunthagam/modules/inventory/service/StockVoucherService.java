package com.setupsworks.marunthagam.modules.inventory.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.inventory.repository.StockVoucherStore;
import com.setupsworks.marunthagam.modules.inventory.repository.StockVoucherStore.BatchRow;
import com.setupsworks.marunthagam.modules.inventory.repository.StockVoucherStore.Header;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.FinancialYearLookup;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists.LookupItem;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Stock inward / outward vouchers (IJX-01): stock that moves without a purchase or a sale. Inward: samples or free goods received
 * from a company (a batch with its number, expiry, MRP and cost, which may be 0). Outward: samples given, own use, a donation
 * (from batches the branch holds). A voucher posts at once with ledger rows only (VOUCHER_IN / VOUCHER_OUT), takes a number from the
 * branch's SV series, is never edited, and a wrong one is reversed with opposite rows. Needs inventory.voucher.view / .manage and
 * work at the branch. Rules (builder's, confidence C): an inward batch must not be expired; an outward line takes an active,
 * unexpired batch and never more than it holds; one line per batch; the reasons are platform lists; a reversal of an inward
 * voucher is refused when its stock has since been used.
 */
@Service
public class StockVoucherService {

    public static final String VIEW = "inventory.voucher.view";
    public static final String MANAGE = "inventory.voucher.manage";
    static final String IN_REASONS = "stock_voucher_in_reason";
    static final String OUT_REASONS = "stock_voucher_out_reason";
    private static final String DOC_TYPE = "SV";
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");
    private static final BigDecimal MAX_QTY = new BigDecimal("100000");
    private static final BigDecimal MAX_MONEY = new BigDecimal("10000000000");

    @Schema(name = "StockVoucherSummary")
    public record Summary(UUID id, String docNo, LocalDate docDate, String direction, String reasonCode, String reasonLabel, UUID branchId,
            String branchName, String partyName, String status, long lines) {
    }

    @Schema(name = "StockVoucherPage")
    public record Page(List<Summary> items, int page, int size, long totalItems, int totalPages) {
    }

    @Schema(name = "StockVoucherLine")
    public record LineView(int lineNo, UUID itemId, String itemName, UUID batchId, String batchNo, LocalDate expiry, String mrp, String unitCost, String qty) {
    }

    @Schema(name = "StockVoucherDetail")
    public record Detail(UUID id, String docNo, LocalDate docDate, String direction, String reasonCode, String reasonLabel, UUID branchId, String branchName,
            String partyName, String reference, String notes, String status, Instant reversedAt, String reverseReason, long version, List<LineView> lines) {
    }

    @Schema(name = "StockVoucherNewLine")
    public record NewLine(UUID itemId, UUID batchId, String batchNo, LocalDate expiry, String mrp, String unitCost, String qty) {
    }

    @Schema(name = "StockVoucherNew")
    public record NewVoucher(UUID branchId, String direction, String reasonCode, String partyName, String reference, String notes, List<NewLine> lines) {
    }

    @Schema(name = "StockVoucherBranch")
    public record BranchOption(UUID id, String name, String code) {
    }

    @Schema(name = "StockVoucherOptions")
    public record Options(List<BranchOption> branches, List<LookupItem> inReasons, List<LookupItem> outReasons, int maxLines, boolean canManage) {
    }

    @Schema(name = "StockVoucherCreated")
    public record Created(Detail voucher, boolean replayed) {
    }

    private final StockVoucherStore store;
    private final LookupLists lookups;
    private final CatalogFacade catalog;
    private final BranchAccess branchAccess;
    private final BranchDirectory branches;
    private final NumberSeriesFacade numbers;
    private final FinancialYearLookup years;
    private final AuditRecorder audit;
    private final PermissionChecker permissions;
    private final Clock clock;

    StockVoucherService(StockVoucherStore store, LookupLists lookups, CatalogFacade catalog, BranchAccess branchAccess, BranchDirectory branches,
            NumberSeriesFacade numbers, FinancialYearLookup years, AuditRecorder audit, PermissionChecker permissions, Clock clock) {
        this.store = store;
        this.lookups = lookups;
        this.catalog = catalog;
        this.branchAccess = branchAccess;
        this.branches = branches;
        this.numbers = numbers;
        this.years = years;
        this.audit = audit;
        this.permissions = permissions;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public Options options() {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        var all = branches.branches(tenantId);
        var mine = branchAccess.usable(tenantId, TenantContext.userId().orElse(null), all.stream().map(BranchDirectory.BranchSummary::id).toList());
        return new Options(all.stream().filter(b -> mine.contains(b.id())).map(b -> new BranchOption(b.id(), b.name(), b.code())).toList(),
                lookups.options(IN_REASONS), lookups.options(OUT_REASONS), MAX_LINES, permissions.has(MANAGE));
    }

    private static final int MAX_LINES = 200;

    @Transactional(readOnly = true)
    public Page list(String direction, String status, UUID branchId, String q, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String dir = direction == null || direction.isBlank() ? null : direction.trim().toUpperCase(Locale.ROOT);
        if (dir != null && !dir.equals("IN") && !dir.equals("OUT")) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_VOUCHER_DIRECTION_INVALID", "Direction must be IN or OUT.");
        }
        String st = status == null || status.isBlank() ? null : status.trim().toUpperCase(Locale.ROOT);
        if (st != null && !st.equals("POSTED") && !st.equals("REVERSED")) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_VOUCHER_STATUS_INVALID", "Status must be POSTED or REVERSED.");
        }
        String search = q == null ? "" : q.trim().replaceAll("\\s+", " ");
        String like = search.isEmpty() ? null : "%" + search.toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        var filter = new StockVoucherStore.Filter(dir, st, branchId, like);
        long total = store.count(tenantId, filter);
        long offset = (long) page * size;
        List<Summary> rows = offset >= total ? List.of() : store.page(tenantId, filter, (int) offset, size).stream()
                .map(h -> new Summary(h.id(), h.docNo(), h.docDate(), h.direction(), h.reasonCode(), label(h), h.branchId(), h.branchName(), h.partyName(), h.status(), h.lineCount())).toList();
        return new Page(rows, page, size, total, (int) ((total + size - 1) / size));
    }

    @Transactional(readOnly = true)
    public Detail get(UUID id) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        return detail(tenantId, find(tenantId, id, false));
    }

    // ------------------------------------------------------------------ post and reverse

    @Transactional
    public Created create(NewVoucher cmd, UUID idempotencyKey) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        if (idempotencyKey != null) {
            Header earlier = store.findByKey(tenantId, idempotencyKey).orElse(null);
            if (earlier != null) {
                return new Created(detail(tenantId, earlier), true);
            }
        }
        String dir = cmd.direction() == null ? "" : cmd.direction().trim().toUpperCase(Locale.ROOT);
        if (!dir.equals("IN") && !dir.equals("OUT")) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_VOUCHER_DIRECTION_INVALID", "Choose inward or outward.").setProperty("field", "direction");
        }
        boolean in = dir.equals("IN");
        UUID branch = usableBranch(tenantId, cmd.branchId());
        String reason = cmd.reasonCode() == null ? "" : cmd.reasonCode().trim();
        if (!lookups.contains(in ? IN_REASONS : OUT_REASONS, reason)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_VOUCHER_REASON_INVALID", "Choose the reason from the list.").setProperty("field", "reasonCode");
        }
        String party = text(cmd.partyName(), "partyName", 200);
        String reference = text(cmd.reference(), "reference", 60);
        String notes = text(cmd.notes(), "notes", 300);
        if (cmd.lines() == null || cmd.lines().isEmpty()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_VOUCHER_LINES_REQUIRED", "Add at least one medicine.").setProperty("field", "lines");
        }
        if (cmd.lines().size() > MAX_LINES) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_VOUCHER_TOO_MANY_LINES", "A voucher can have at most " + MAX_LINES + " lines. Split it.").setProperty("field", "lines");
        }
        Instant now = clock.instant();
        LocalDate today = LocalDate.now(clock.withZone(BUSINESS_ZONE));
        UUID fyId = years.forBranchOn(branch, today).orElseThrow(() -> new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "INVENTORY_VOUCHER_NO_FINANCIAL_YEAR",
                "There is no financial year for today's date. Ask the owner to set up the books.")).id();
        String docNo = numbers.next(branch, DOC_TYPE, fyId, null).number();
        UUID id = Uuids.v7();
        try {
            store.insertHeader(new StockVoucherStore.NewHeader(tenantId, id, branch, fyId, docNo, today, dir, reason, party, reference, notes, idempotencyKey, userId, now));
        } catch (DuplicateKeyException e) {
            Header earlier = idempotencyKey == null ? null : store.findByKey(tenantId, idempotencyKey).orElse(null);
            if (earlier == null) {
                throw e;
            }
            return new Created(detail(tenantId, earlier), true);
        }
        Set<String> seen = new HashSet<>();
        int no = 1;
        for (int i = 0; i < cmd.lines().size(); i++) {
            NewLine l = cmd.lines().get(i);
            String at = "lines[" + i + "].";
            BigDecimal qty = number(l.qty(), at + "qty", MAX_QTY, 3, false);
            if (in) {
                inward(tenantId, branch, id, no++, l, qty, today, at, seen, userId, now);
            } else {
                outward(tenantId, branch, id, no++, l, qty, today, at, seen, userId, now);
            }
        }
        Detail d = detail(tenantId, store.find(tenantId, id, false).orElseThrow());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.STOCK_VOUCHER, id, "Stock " + (in ? "inward" : "outward") + " voucher " + docNo + " (" + d.reasonLabel() + ")"));
        return new Created(d, false);
    }

    private void inward(UUID tenantId, UUID branch, UUID id, int no, NewLine l, BigDecimal qty, LocalDate today, String at, Set<String> seen, UUID userId, Instant now) {
        var item = l.itemId() == null ? null : catalog.findItem(l.itemId()).orElse(null);
        if (item == null) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "INVENTORY_VOUCHER_ITEM_NOT_FOUND", "One of the medicines doesn't exist.").setProperty("field", at + "itemId");
        }
        if (!item.active()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "INVENTORY_VOUCHER_ITEM_INACTIVE", item.name() + " is switched off.").setProperty("field", at + "itemId");
        }
        String batchNo = l.batchNo() == null ? "" : l.batchNo().trim();
        if (batchNo.isEmpty() || batchNo.length() > 40 || batchNo.matches(".*\\p{Cntrl}.*")) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_VOUCHER_BATCH_INVALID", "Enter the batch number (up to 40 characters).").setProperty("field", at + "batchNo");
        }
        if (l.expiry() == null || l.expiry().isBefore(today)) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "INVENTORY_VOUCHER_EXPIRED", "Expired stock can't be received. Check the expiry date.").setProperty("field", at + "expiry");
        }
        BigDecimal mrp = number(l.mrp(), at + "mrp", MAX_MONEY, 4, false);
        BigDecimal cost = l.unitCost() == null || l.unitCost().isBlank() ? BigDecimal.ZERO : number(l.unitCost(), at + "unitCost", MAX_MONEY, 4, true);
        UUID batch = store.receiveBatch(tenantId, branch, item.id(), batchNo, l.expiry(), mrp, cost, userId, now);
        if (!seen.add(batch.toString())) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "INVENTORY_VOUCHER_DUPLICATE_BATCH", "This batch is already on the voucher. Change its quantity instead.").setProperty("field", at + "batchNo");
        }
        UUID line = store.insertLine(tenantId, id, no, item.id(), batch, batchNo, l.expiry(), mrp, cost, qty, userId, now);
        store.credit(tenantId, branch, batch, qty, "VOUCHER_IN", id, line, userId, now);
    }

    private void outward(UUID tenantId, UUID branch, UUID id, int no, NewLine l, BigDecimal qty, LocalDate today, String at, Set<String> seen, UUID userId, Instant now) {
        BatchRow b = l.batchId() == null ? null : store.lockBatch(tenantId, branch, l.batchId()).orElse(null);
        if (b == null) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "INVENTORY_VOUCHER_BATCH_NOT_FOUND", "One of the batches isn't in this branch.").setProperty("field", at + "batchId");
        }
        if (!seen.add(b.id().toString())) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "INVENTORY_VOUCHER_DUPLICATE_BATCH", "This batch is already on the voucher. Change its quantity instead.").setProperty("field", at + "batchId");
        }
        if (!"ACTIVE".equals(b.status()) || b.expiry().isBefore(today)) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "INVENTORY_VOUCHER_BATCH_NOT_USABLE", "Batch " + b.batchNo() + " is expired, blocked or recalled, so it can't be given out here.").setProperty("field", at + "batchId");
        }
        UUID line = store.insertLine(tenantId, id, no, b.itemId(), b.id(), b.batchNo(), b.expiry(), b.mrp(), BigDecimal.ZERO, qty, userId, now);
        if (!store.debit(tenantId, branch, b.id(), qty, "VOUCHER_OUT", id, line, userId, now)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "INVENTORY_INSUFFICIENT_STOCK", "Batch " + b.batchNo() + " doesn't hold that much.").setProperty("field", at + "qty");
        }
    }

    /** Reverses a posted voucher with opposite ledger rows; an inward one only while its stock is still there. */
    @Transactional
    public Detail reverse(UUID id, String reason, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        Header h = find(tenantId, id, true);
        usableBranch(tenantId, h.branchId());
        if (Versions.fromIfMatch(ifMatch) != h.version()) {
            throw conflict();
        }
        if (!"POSTED".equals(h.status())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "INVENTORY_VOUCHER_NOT_POSTED", "This voucher is already reversed.");
        }
        String why = reason == null ? "" : reason.trim();
        if (why.length() < 3 || why.length() > 200 || why.matches(".*\\p{Cntrl}.*")) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_VOUCHER_REASON_TEXT_INVALID", "Give a reason of 3 to 200 characters.").setProperty("field", "reason");
        }
        Instant now = clock.instant();
        boolean in = "IN".equals(h.direction());
        for (StockVoucherStore.Line l : store.lines(tenantId, id)) {
            if (in) {
                if (!store.debit(tenantId, h.branchId(), l.batchId(), l.qty(), "VOUCHER_OUT", id, l.id(), userId, now)) {
                    throw new MarunthagamException(HttpStatus.CONFLICT, "INVENTORY_STOCK_ALREADY_USED",
                            "Some of this stock has already been sold or moved, so the voucher can't be reversed. Use a stock adjustment instead.");
                }
            } else {
                store.credit(tenantId, h.branchId(), l.batchId(), l.qty(), "VOUCHER_IN", id, l.id(), userId, now);
            }
        }
        if (!store.reverse(tenantId, id, h.version(), why, userId, now)) {
            throw conflict();
        }
        audit.record(AuditEvent.of(AuditAction.REVERSE, AuditEntity.STOCK_VOUCHER, id, "Reversed stock voucher " + h.docNo() + ": " + why));
        return detail(tenantId, find(tenantId, id, false));
    }

    // ------------------------------------------------------------------ helpers

    private UUID usableBranch(UUID tenantId, UUID wanted) {
        var all = branches.branches(tenantId).stream().map(BranchDirectory.BranchSummary::id).toList();
        Set<UUID> mine = branchAccess.usable(tenantId, TenantContext.userId().orElse(null), all);
        if (wanted == null || !mine.contains(wanted)) {
            if (wanted == null && mine.size() == 1) {
                return mine.iterator().next();
            }
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_VOUCHER_BRANCH_INVALID", "Choose one of the branches you work at.").setProperty("field", "branchId");
        }
        return wanted;
    }

    private Header find(UUID tenantId, UUID id, boolean forUpdate) {
        return store.find(tenantId, id, forUpdate).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "INVENTORY_VOUCHER_NOT_FOUND", "This voucher doesn't exist."));
    }

    private static MarunthagamException conflict() {
        return new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
    }

    private static BigDecimal number(String text, String field, BigDecimal max, int scale, boolean zeroOk) {
        try {
            BigDecimal v = new BigDecimal(text == null ? "" : text.trim());
            if ((zeroOk ? v.signum() >= 0 : v.signum() > 0) && v.compareTo(max) < 0 && v.scale() <= scale) {
                return v;
            }
        } catch (NumberFormatException ignored) {
            // falls through
        }
        throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_VOUCHER_NUMBER_INVALID",
                (zeroOk ? "Enter 0 or more" : "Enter an amount above 0") + ", with up to " + scale + " decimals.").setProperty("field", field);
    }

    private static String text(String v, String field, int max) {
        if (v == null || v.isBlank()) {
            return null;
        }
        String t = v.trim();
        if (t.length() > max || t.matches(".*\\p{Cntrl}.*")) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_VOUCHER_TEXT_INVALID", "Keep this under " + max + " characters, on one line.").setProperty("field", field);
        }
        return t;
    }

    private String label(Header h) {
        return lookups.options("IN".equals(h.direction()) ? IN_REASONS : OUT_REASONS).stream().filter(o -> o.code().equals(h.reasonCode())).map(LookupItem::label).findFirst().orElse(h.reasonCode());
    }

    private Detail detail(UUID tenantId, Header h) {
        List<LineView> lines = new ArrayList<>();
        store.lines(tenantId, h.id()).forEach(l -> lines.add(new LineView(l.lineNo(), l.itemId(), l.itemName(), l.batchId(), l.batchNo(), l.expiry(),
                l.mrp().toPlainString(), l.unitCost().toPlainString(), l.qty().toPlainString())));
        return new Detail(h.id(), h.docNo(), h.docDate(), h.direction(), h.reasonCode(), label(h), h.branchId(), h.branchName(), h.partyName(), h.reference(), h.notes(),
                h.status(), h.reversedAt(), h.reverseReason(), h.version(), lines);
    }
}
