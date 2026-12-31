package com.setupsworks.marunthagam.modules.inventory.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.inventory.repository.StockCountStore;
import com.setupsworks.marunthagam.modules.inventory.repository.StockCountStore.Header;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.FinancialYearLookup;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Physical stock count / cycle count (INV-09). A count snapshots what the system holds of each batch of a branch (the whole
 * branch, or only chosen medicines for a cycle count); people enter what is on the shelf; posting writes each difference as one
 * COUNT row in the ledger. The difference is counted minus the snapshot and is applied to the balance as it is when posted, so
 * sales made while counting stay valid; a balance that would go below zero refuses the post (409). Lines left empty are not
 * adjusted. Counting needs inventory.count.manage, posting inventory.count.post (a manager's step), both at a branch the person
 * works at. A posted count is never edited. Rules (builder's, confidence C): one batch per line, whole branch counts only batches
 * that hold stock, a batch found on the shelf that the system doesn't know is added by a stock voucher, not here.
 */
@Service
public class StockCountService {

    public static final String VIEW = "inventory.count.view";
    public static final String MANAGE = "inventory.count.manage";
    public static final String POST = "inventory.count.post";
    private static final String DOC_TYPE = "SC";
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");
    private static final BigDecimal MAX_QTY = new BigDecimal("100000");

    @Schema(name = "StockCountSummary")
    public record Summary(UUID id, String docNo, LocalDate docDate, UUID branchId, String branchName, String scope, String status, long lines, long counted, long differences) {
    }

    @Schema(name = "StockCountPage")
    public record Page(List<Summary> items, int page, int size, long totalItems, int totalPages) {
    }

    @Schema(name = "StockCountLine")
    public record LineView(UUID id, int lineNo, UUID itemId, String itemName, UUID batchId, String batchNo, LocalDate expiry, String systemQty, String countedQty,
            String varianceQty, String varianceValue) {
    }

    @Schema(name = "StockCountDetail")
    public record Detail(UUID id, String docNo, LocalDate docDate, UUID branchId, String branchName, String scope, String status, String notes, Instant postedAt,
            String cancelReason, long version, long counted, long differences, String totalVarianceValue, List<LineView> lines) {
    }

    @Schema(name = "StockCountNew")
    public record NewCount(UUID branchId, String scope, List<UUID> itemIds, String notes) {
    }

    @Schema(name = "StockCountEntry")
    public record Entry(UUID lineId, String countedQty) {
    }

    @Schema(name = "StockCountBranch")
    public record BranchOption(UUID id, String name, String code) {
    }

    @Schema(name = "StockCountOptions")
    public record Options(List<BranchOption> branches, int maxLines, int maxItems, boolean canManage, boolean canPost) {
    }

    @Schema(name = "StockCountCreated")
    public record Created(Detail count, boolean replayed) {
    }

    private final StockCountStore store;
    private final StockCountProperties properties;
    private final BranchAccess branchAccess;
    private final BranchDirectory branches;
    private final NumberSeriesFacade numbers;
    private final FinancialYearLookup years;
    private final AuditRecorder audit;
    private final PermissionChecker permissions;
    private final Clock clock;

    StockCountService(StockCountStore store, StockCountProperties properties, BranchAccess branchAccess, BranchDirectory branches, NumberSeriesFacade numbers,
            FinancialYearLookup years, AuditRecorder audit, PermissionChecker permissions, Clock clock) {
        this.store = store;
        this.properties = properties;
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
        return new Options(all.stream().filter(b -> mine.contains(b.id())).map(b -> new BranchOption(b.id(), b.name(), b.code())).toList(), properties.maxLines(),
                properties.maxItems(), permissions.has(MANAGE), permissions.has(POST));
    }

    @Transactional(readOnly = true)
    public Page list(String status, UUID branchId, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String st = status == null || status.isBlank() ? null : status.trim().toUpperCase(Locale.ROOT);
        if (st != null && !Set.of("COUNTING", "POSTED", "CANCELLED").contains(st)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_COUNT_STATUS_INVALID", "Status must be COUNTING, POSTED or CANCELLED.");
        }
        var filter = new StockCountStore.Filter(st, branchId);
        long total = store.count(tenantId, filter);
        long offset = (long) page * size;
        List<Summary> rows = offset >= total ? List.of() : store.page(tenantId, filter, (int) offset, size).stream()
                .map(h -> new Summary(h.id(), h.docNo(), h.docDate(), h.branchId(), h.branchName(), h.scope(), h.status(), h.lines(), h.counted(), h.differences())).toList();
        return new Page(rows, page, size, total, (int) ((total + size - 1) / size));
    }

    @Transactional(readOnly = true)
    public Detail get(UUID id) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        return detail(tenantId, find(tenantId, id, false));
    }

    // ------------------------------------------------------------------ start, count, post, cancel

    @Transactional
    public Created create(NewCount cmd, UUID idempotencyKey) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        if (idempotencyKey != null) {
            Header earlier = store.findByKey(tenantId, idempotencyKey).orElse(null);
            if (earlier != null) {
                return new Created(detail(tenantId, earlier), true);
            }
        }
        UUID branch = usableBranch(tenantId, cmd.branchId());
        String scope = cmd.scope() == null ? "ALL" : cmd.scope().trim().toUpperCase(Locale.ROOT);
        if (!scope.equals("ALL") && !scope.equals("ITEMS")) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_COUNT_SCOPE_INVALID", "Count the whole branch or chosen medicines.").setProperty("field", "scope");
        }
        List<UUID> items = null;
        if (scope.equals("ITEMS")) {
            items = cmd.itemIds() == null ? List.of() : cmd.itemIds().stream().distinct().toList();
            if (items.isEmpty() || items.size() > properties.maxItems()) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_COUNT_ITEMS_INVALID", "Choose 1 to " + properties.maxItems() + " medicines to count.").setProperty("field", "itemIds");
            }
        }
        String notes = cmd.notes() == null || cmd.notes().isBlank() ? null : cmd.notes().trim();
        if (notes != null && (notes.length() > 300 || notes.matches(".*\\p{Cntrl}.*"))) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_COUNT_NOTES_INVALID", "Notes can be up to 300 characters, on one line.").setProperty("field", "notes");
        }
        var snapshot = store.snapshot(tenantId, branch, items, properties.maxLines() + 1);
        if (snapshot.isEmpty()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "INVENTORY_COUNT_NOTHING_TO_COUNT", "There is no stock to count with these choices.");
        }
        if (snapshot.size() > properties.maxLines()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "INVENTORY_COUNT_TOO_MANY_LINES", "That is more than " + properties.maxLines() + " batches. Count by medicines instead.");
        }
        Instant now = clock.instant();
        LocalDate today = LocalDate.now(clock.withZone(BUSINESS_ZONE));
        UUID fyId = years.forBranchOn(branch, today).orElseThrow(() -> new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "INVENTORY_COUNT_NO_FINANCIAL_YEAR",
                "There is no financial year for today's date. Ask the owner to set up the books.")).id();
        String docNo = numbers.next(branch, DOC_TYPE, fyId, null).number();
        UUID id = Uuids.v7();
        try {
            store.insertHeader(tenantId, id, branch, fyId, docNo, today, scope, notes, idempotencyKey, userId, now);
        } catch (DuplicateKeyException e) {
            Header earlier = idempotencyKey == null ? null : store.findByKey(tenantId, idempotencyKey).orElse(null);
            if (earlier == null) {
                throw e;
            }
            return new Created(detail(tenantId, earlier), true);
        }
        int no = 1;
        for (var s : snapshot) {
            store.insertLine(tenantId, id, no++, s, userId, now);
        }
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.STOCK_COUNT, id, "Started stock count " + docNo + " (" + snapshot.size() + " batches)"));
        return new Created(detail(tenantId, store.find(tenantId, id, false).orElseThrow()), false);
    }

    /** Saves what was counted: a quantity per line, or empty to clear it. Only while counting. */
    @Transactional
    public Detail enter(UUID id, List<Entry> entries, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        Header h = find(tenantId, id, true);
        usableBranch(tenantId, h.branchId());
        checkVersion(h, ifMatch);
        counting(h);
        if (entries == null || entries.isEmpty()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_COUNT_ENTRIES_REQUIRED", "Enter at least one counted quantity.").setProperty("field", "entries");
        }
        Instant now = clock.instant();
        Set<UUID> seen = new HashSet<>();
        for (int i = 0; i < entries.size(); i++) {
            Entry e = entries.get(i);
            String at = "entries[" + i + "].countedQty";
            if (e.lineId() == null || !seen.add(e.lineId())) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_COUNT_ENTRIES_INVALID", "Each line can be entered once.").setProperty("field", at);
            }
            BigDecimal qty = null;
            if (e.countedQty() != null && !e.countedQty().isBlank()) {
                try {
                    qty = new BigDecimal(e.countedQty().trim());
                } catch (NumberFormatException ex) {
                    qty = BigDecimal.valueOf(-1);
                }
                if (qty.signum() < 0 || qty.compareTo(MAX_QTY) >= 0 || qty.scale() > 3) {
                    throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_COUNT_QTY_INVALID", "Enter 0 or more and below 100000, with up to 3 decimals.").setProperty("field", at);
                }
            }
            if (!store.setCounted(tenantId, id, e.lineId(), qty, userId, now)) {
                throw new MarunthagamException(HttpStatus.NOT_FOUND, "INVENTORY_COUNT_LINE_NOT_FOUND", "One of these lines isn't on this count.").setProperty("field", at);
            }
        }
        store.touch(tenantId, id, userId, now);
        return detail(tenantId, find(tenantId, id, false));
    }

    /** Writes every difference into the ledger and closes the count. */
    @Transactional
    public Detail post(UUID id, String ifMatch) {
        permissions.require(POST);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        Header h = find(tenantId, id, true);
        usableBranch(tenantId, h.branchId());
        checkVersion(h, ifMatch);
        counting(h);
        var lines = store.lines(tenantId, id);
        if (lines.stream().noneMatch(l -> l.countedQty() != null)) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "INVENTORY_COUNT_NOTHING_COUNTED", "Enter at least one counted quantity before posting.");
        }
        Instant now = clock.instant();
        // Locks in batch order, like every writer of a balance, so two postings can't deadlock.
        TreeMap<UUID, StockCountStore.Line> byBatch = new TreeMap<>();
        lines.forEach(l -> byBatch.put(l.batchId(), l));
        long moved = 0;
        for (var l : byBatch.values()) {
            if (l.countedQty() == null) {
                continue;
            }
            BigDecimal variance = l.countedQty().subtract(l.systemQty());
            store.setVariance(tenantId, l.id(), variance);
            if (variance.signum() == 0) {
                continue;
            }
            BigDecimal current = store.lockBalance(tenantId, l.batchId()).orElse(BigDecimal.ZERO);
            if (current.add(variance).signum() < 0) {
                throw new MarunthagamException(HttpStatus.CONFLICT, "INVENTORY_COUNT_BALANCE_NEGATIVE",
                        "Batch " + l.batchNo() + " of " + l.itemName() + " has sold since the count began, so this difference would take it below zero. Count it again.");
            }
            store.applyVariance(tenantId, h.branchId(), l.batchId(), variance, id, l.id(), userId, now);
            moved++;
        }
        if (!store.post(tenantId, id, h.version(), userId, now)) {
            throw conflict();
        }
        Detail d = detail(tenantId, find(tenantId, id, false));
        audit.record(AuditEvent.of(AuditAction.POST, AuditEntity.STOCK_COUNT, id, "Posted stock count " + h.docNo() + ": " + moved + " differences, value " + d.totalVarianceValue()));
        return d;
    }

    @Transactional
    public Detail cancel(UUID id, String reason, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        Header h = find(tenantId, id, true);
        usableBranch(tenantId, h.branchId());
        checkVersion(h, ifMatch);
        counting(h);
        String why = reason == null ? "" : reason.trim();
        if (why.length() < 3 || why.length() > 200 || why.matches(".*\\p{Cntrl}.*")) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_COUNT_REASON_INVALID", "Give a reason of 3 to 200 characters.").setProperty("field", "reason");
        }
        if (!store.cancel(tenantId, id, h.version(), why, userId, clock.instant())) {
            throw conflict();
        }
        audit.record(AuditEvent.of(AuditAction.CANCEL, AuditEntity.STOCK_COUNT, id, "Cancelled stock count " + h.docNo() + ": " + why));
        return detail(tenantId, find(tenantId, id, false));
    }

    // ------------------------------------------------------------------ helpers

    private UUID usableBranch(UUID tenantId, UUID wanted) {
        var all = branches.branches(tenantId).stream().map(BranchDirectory.BranchSummary::id).toList();
        Set<UUID> mine = branchAccess.usable(tenantId, TenantContext.userId().orElse(null), all);
        if (wanted == null && mine.size() == 1) {
            return mine.iterator().next();
        }
        if (wanted == null || !mine.contains(wanted)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "INVENTORY_COUNT_BRANCH_INVALID", "Choose one of the branches you work at.").setProperty("field", "branchId");
        }
        return wanted;
    }

    private Header find(UUID tenantId, UUID id, boolean forUpdate) {
        return store.find(tenantId, id, forUpdate).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "INVENTORY_COUNT_NOT_FOUND", "This count doesn't exist."));
    }

    private static void counting(Header h) {
        if (!"COUNTING".equals(h.status())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "INVENTORY_COUNT_NOT_COUNTING", "This count is " + h.status().toLowerCase(Locale.ROOT) + ", so it can't be changed.");
        }
    }

    private static void checkVersion(Header h, String ifMatch) {
        if (Versions.fromIfMatch(ifMatch) != h.version()) {
            throw conflict();
        }
    }

    private static MarunthagamException conflict() {
        return new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT", "Someone else changed this just now. Reload to see the latest and try again.");
    }

    private Detail detail(UUID tenantId, Header h) {
        boolean posted = "POSTED".equals(h.status());
        BigDecimal total = BigDecimal.ZERO;
        List<LineView> views = new ArrayList<>();
        for (var l : store.lines(tenantId, h.id())) {
            BigDecimal variance = posted ? l.varianceQty() : l.countedQty() == null ? null : l.countedQty().subtract(l.systemQty());
            BigDecimal value = variance == null ? null : variance.multiply(l.unitCost()).setScale(2, RoundingMode.HALF_UP);
            if (value != null) {
                total = total.add(value);
            }
            views.add(new LineView(l.id(), l.lineNo(), l.itemId(), l.itemName(), l.batchId(), l.batchNo(), l.expiry(), plain(l.systemQty()), l.countedQty() == null ? null : plain(l.countedQty()),
                    variance == null ? null : plain(variance), value == null ? null : value.toPlainString()));
        }
        return new Detail(h.id(), h.docNo(), h.docDate(), h.branchId(), h.branchName(), h.scope(), h.status(), h.notes(), h.postedAt(), h.cancelReason(), h.version(), h.counted(),
                h.differences(), total.setScale(2, RoundingMode.HALF_UP).toPlainString(), views);
    }

    private static String plain(BigDecimal v) {
        return v.stripTrailingZeros().toPlainString();
    }
}
