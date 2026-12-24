package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.sales.domain.DispatchCheckRules;
import com.setupsworks.marunthagam.modules.sales.domain.DispatchCheckRules.Expected;
import com.setupsworks.marunthagam.modules.sales.domain.DispatchCheckRules.Outcome;
import com.setupsworks.marunthagam.modules.sales.domain.DispatchCheckRules.Row;
import com.setupsworks.marunthagam.modules.sales.domain.DispatchCheckRules.Scanned;
import com.setupsworks.marunthagam.modules.sales.domain.SalesOrderRules;
import com.setupsworks.marunthagam.modules.sales.repository.DeliveryChallanStore;
import com.setupsworks.marunthagam.modules.sales.repository.DispatchCheckStore;
import com.setupsworks.marunthagam.modules.sales.repository.DispatchCheckStore.Check;
import com.setupsworks.marunthagam.modules.sales.repository.DispatchCheckStore.ItemRef;
import com.setupsworks.marunthagam.modules.sales.repository.DispatchCheckStore.Scan;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Dispatch checking (WHS-19): scan every medicine and batch of a PACKED delivery challan against the challan before it
 * leaves. Reading needs {@code sales.dispatch-check.view}; everything that changes a check needs
 * {@code sales.dispatch-check.manage}. Tenant from the token only.
 *
 * <p>Rules this task set itself (⚠ Prakalya to confirm; also in the module AGENTS.md):
 * <ul>
 * <li>One check per challan, opened on a PACKED challan at a branch the person works at. Several people scan into the
 * same check at the same time; each scan keeps who made it, and their names go on the packing slip.</li>
 * <li>A scan is a barcode (or item code), a batch number the branch holds for that medicine, and a quantity (1 by
 * default). Goods expected per medicine = challan quantity + free quantity.</li>
 * <li>Mismatch alerts: SHORT, OVER, or UNEXPECTED (a medicine that is not on the challan). A scan can be removed, by
 * whoever made it or by a manager, only while the check is open.</li>
 * <li>A check is COMPLETED only when every medicine matches exactly; it can't be reopened. A scan that finds a
 * medicine not on the challan is saved (so the alert is visible) but blocks completion until it is removed.</li>
 * </ul>
 */
@Service
public class DispatchCheckService {

    public static final String VIEW = "sales.dispatch-check.view";
    public static final String MANAGE = "sales.dispatch-check.manage";
    /** Whoever holds the challan manage permission may remove someone else's scan. */
    private static final String SUPERVISE = DeliveryChallanService.MANAGE;

    private final DispatchCheckStore store;
    private final DeliveryChallanStore challans;
    private final BranchAccess branchAccess;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    DispatchCheckService(DispatchCheckStore store, DeliveryChallanStore challans, BranchAccess branchAccess,
            PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.challans = challans;
        this.branchAccess = branchAccess;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ what the screens receive

    @Schema(name = "DispatchCheckSummary")
    public record Summary(UUID id, UUID challanId, String challanNo, String customerName, String status,
            Instant startedAt, Instant completedAt, long version) {
    }

    @Schema(name = "DispatchCheckRow")
    public record RowView(UUID itemId, String itemCode, String itemName, String expected, String scanned,
            String outcome) {
    }

    @Schema(name = "DispatchCheckScan")
    public record ScanView(UUID id, UUID itemId, String itemCode, String itemName, String batchNo, String qty,
            UUID scannedBy, String scannedByName, Instant scannedAt) {
    }

    @Schema(name = "DispatchCheckDetail")
    public record Detail(UUID id, UUID challanId, String challanNo, String challanStatus, String customerName,
            String status, Instant startedAt, Instant completedAt, String completedByName, long version,
            boolean allMatch, List<String> checkers, List<RowView> rows, List<ScanView> scans) {
    }

    @Schema(name = "DispatchCheckScanResult")
    public record ScanResult(Detail check, ScanView scan, String outcome, String message) {
    }

    @Schema(name = "DispatchCheckPage")
    public record ListPage(List<Summary> items) {
    }

    public record NewScan(String code, String batchNo, String qty) {
    }

    // ------------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public ListPage list(String status) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String s = status == null || status.isBlank() ? null : status.trim().toUpperCase();
        if (s != null && !Set.of("OPEN", "COMPLETED").contains(s)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_DISPATCH_CHECK_STATUS_INVALID",
                    "Status must be OPEN or COMPLETED.").setProperty("field", "status");
        }
        return new ListPage(store.list(tenantId, s, 200).stream()
                .map(c -> new Summary(c.id(), c.challanId(), c.challanNo(), c.customerName(), c.status(), c.startedAt(),
                        c.completedAt(), c.version())).toList());
    }

    @Transactional(readOnly = true)
    public Detail get(UUID id) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        return detail(tenantId, find(tenantId, id, false));
    }

    /** The check of a challan, or empty when nobody has started one. */
    @Transactional(readOnly = true)
    public Detail forChallan(UUID challanId) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        return store.findByChallan(tenantId, challanId).map(c -> detail(tenantId, c)).orElseThrow(() ->
                new MarunthagamException(HttpStatus.NOT_FOUND, "SALES_DISPATCH_CHECK_NOT_FOUND",
                        "Nobody has started checking this challan."));
    }

    // ------------------------------------------------------------------ writes

    /** Opens the check of a packed challan; if one is already open it is returned (so two checkers share it). */
    @Transactional
    public Detail start(UUID challanId) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        Check earlier = store.findByChallan(tenantId, challanId).orElse(null);
        if (earlier != null) {
            return detail(tenantId, earlier);
        }
        DeliveryChallanStore.Header challan = challans.find(tenantId, challanId, true).orElseThrow(() ->
                new MarunthagamException(HttpStatus.NOT_FOUND, "SALES_CHALLAN_NOT_FOUND", "This delivery challan doesn't exist."));
        if (!"PACKED".equals(challan.status())) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_DISPATCH_CHECK_NOT_PACKED",
                    "Only a packed challan can be checked. This one is " + challan.status().toLowerCase() + ".");
        }
        requireBranch(tenantId, challan.branchId());
        UUID id;
        try {
            id = store.insert(tenantId, challan.branchId(), challanId, userId, clock.instant());
        } catch (DuplicateKeyException e) { // another checker opened it at the same moment
            return detail(tenantId, store.findByChallan(tenantId, challanId).orElseThrow(() -> e));
        }
        Detail created = detail(tenantId, find(tenantId, id, false));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.DISPATCH_CHECK, id,
                "Started checking delivery challan " + challan.docNo())
                .after(Map.of("challanId", challanId.toString(), "status", "OPEN")));
        return created;
    }

    @Transactional
    public ScanResult scan(UUID id, NewScan cmd) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        Check check = find(tenantId, id, true);
        requireOpen(check);
        String code = cmd.code() == null ? "" : cmd.code().trim();
        if (code.isEmpty() || code.length() > 48) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_DISPATCH_CHECK_CODE_INVALID",
                    "Scan the barcode or type the item code (up to 48 characters).").setProperty("field", "code");
        }
        String batch = cmd.batchNo() == null ? "" : cmd.batchNo().trim();
        if (batch.isEmpty() || batch.length() > DispatchCheckRules.BATCH_MAX) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_DISPATCH_CHECK_BATCH_INVALID",
                    "Enter the batch number, up to " + DispatchCheckRules.BATCH_MAX + " characters.")
                    .setProperty("field", "batchNo");
        }
        BigDecimal qty = SalesOrderRules.qty(cmd.qty() == null || cmd.qty().isBlank() ? "1" : cmd.qty(), "qty");
        ItemRef item = store.itemByCode(tenantId, code).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "SALES_DISPATCH_CHECK_ITEM_NOT_FOUND", "No medicine has this barcode or code.")
                .setProperty("field", "code"));
        if (!store.batchExists(tenantId, check.branchId(), item.id(), batch)) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_DISPATCH_CHECK_BATCH_UNKNOWN",
                    item.name() + " has no batch " + batch + " at this branch. Check the batch number on the strip.")
                    .setProperty("field", "batchNo");
        }
        UUID scanId = store.insertScan(tenantId, id, item.id(), batch, qty, userId, clock.instant());
        store.touch(tenantId, id, userId, clock.instant());
        Detail after = detail(tenantId, find(tenantId, id, false));
        RowView row = after.rows().stream().filter(r -> r.itemId().equals(item.id())).findFirst().orElseThrow();
        ScanView scan = after.scans().stream().filter(s -> s.id().equals(scanId)).findFirst().orElseThrow();
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.DISPATCH_CHECK, id,
                "Scanned " + item.name() + " batch " + batch + " for challan " + check.challanNo())
                .after(Map.of("itemId", item.id().toString(), "batchNo", batch, "qty", qty(qty), "outcome", row.outcome())));
        return new ScanResult(after, scan, row.outcome(), message(row));
    }

    @Transactional
    public Detail removeScan(UUID id, UUID scanId) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        Check check = find(tenantId, id, true);
        requireOpen(check);
        Scan scan = store.findScan(tenantId, id, scanId).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "SALES_DISPATCH_CHECK_SCAN_NOT_FOUND", "This scan doesn't exist."));
        if (!scan.scannedBy().equals(userId) && !permissions.has(SUPERVISE)) {
            throw new MarunthagamException(HttpStatus.FORBIDDEN, "SALES_DISPATCH_CHECK_SCAN_NOT_YOURS",
                    "Only the person who scanned this, or a manager, can remove it.");
        }
        store.deleteScan(tenantId, scanId);
        store.touch(tenantId, id, userId, clock.instant());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.DISPATCH_CHECK, id,
                "Removed a scan of " + scan.itemName() + " from the check of challan " + check.challanNo())
                .before(Map.of("itemId", scan.itemId().toString(), "batchNo", scan.batchNo(), "qty", qty(scan.qty()))));
        return detail(tenantId, find(tenantId, id, false));
    }

    @Transactional
    public Detail complete(UUID id, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        Check check = find(tenantId, id, true);
        if (Versions.fromIfMatch(ifMatch) != check.version()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        requireOpen(check);
        Detail now = detail(tenantId, check);
        if (!now.allMatch()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_DISPATCH_CHECK_MISMATCH",
                    "Some medicines don't match the challan. Fix the shortages and extras before completing.");
        }
        store.markCompleted(tenantId, id, userId, clock.instant());
        Detail after = detail(tenantId, find(tenantId, id, false));
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.DISPATCH_CHECK, id,
                "Completed the check of challan " + check.challanNo()).before(Map.of("status", "OPEN"))
                .after(Map.of("status", "COMPLETED", "checkers", String.join(", ", after.checkers()))));
        return after;
    }

    // ------------------------------------------------------------------ helpers

    private void requireBranch(UUID tenantId, UUID branchId) {
        Set<UUID> usable = branchAccess.usable(tenantId, TenantContext.userId().orElse(null), List.of(branchId));
        if (!usable.contains(branchId)) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_DISPATCH_CHECK_BRANCH_INVALID",
                    "This challan belongs to a branch you don't work at.");
        }
    }

    private static void requireOpen(Check c) {
        if (!"OPEN".equals(c.status())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "SALES_DISPATCH_CHECK_CLOSED",
                    "This check is already completed.");
        }
    }

    private Check find(UUID tenantId, UUID id, boolean forUpdate) {
        return store.find(tenantId, id, forUpdate).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "SALES_DISPATCH_CHECK_NOT_FOUND", "This dispatch check doesn't exist."));
    }

    private Detail detail(UUID tenantId, Check c) {
        List<DeliveryChallanStore.Line> lines = challans.lines(tenantId, c.challanId());
        List<Scan> scans = store.scans(tenantId, c.id());
        Map<UUID, String[]> names = new LinkedHashMap<>();
        lines.forEach(l -> names.put(l.itemId(), new String[] {l.itemCode(), l.itemName()}));
        scans.forEach(s -> names.putIfAbsent(s.itemId(), new String[] {s.itemCode(), s.itemName()}));
        // The same medicine may sit on two order lines of one challan: its expected quantity is their sum.
        Map<UUID, BigDecimal> expected = new LinkedHashMap<>();
        lines.forEach(l -> expected.merge(l.itemId(), l.qty().add(l.freeQty()), BigDecimal::add));
        List<Row> rows = DispatchCheckRules.reconcile(
                expected.entrySet().stream().map(e -> new Expected(e.getKey(), e.getValue())).toList(),
                scans.stream().map(s -> new Scanned(s.itemId(), s.qty())).toList());
        List<RowView> views = rows.stream().map(r -> new RowView(r.itemId(), names.get(r.itemId())[0],
                names.get(r.itemId())[1], qty(r.expected()), qty(r.scanned()), r.outcome().name())).toList();
        List<String> checkers = scans.stream().map(Scan::scannedByName).filter(n -> n != null).distinct().toList();
        List<ScanView> scanViews = scans.stream().map(s -> new ScanView(s.id(), s.itemId(), s.itemCode(), s.itemName(),
                s.batchNo(), qty(s.qty()), s.scannedBy(), s.scannedByName(), s.scannedAt())).toList();
        return new Detail(c.id(), c.challanId(), c.challanNo(), c.challanStatus(), c.customerName(), c.status(),
                c.startedAt(), c.completedAt(), c.completedByName(), c.version(), DispatchCheckRules.allMatch(rows),
                checkers, views, scanViews);
    }

    private static String message(RowView r) {
        return switch (Outcome.valueOf(r.outcome())) {
            case MATCH -> r.itemName() + " matches the challan (" + r.scanned() + ").";
            case SHORT -> r.itemName() + ": " + r.scanned() + " of " + r.expected() + " scanned so far.";
            case OVER -> r.itemName() + ": " + r.scanned() + " scanned but the challan has " + r.expected() + ".";
            case UNEXPECTED -> r.itemName() + " is not on this challan. Remove the scan.";
        };
    }

    private static String qty(BigDecimal v) {
        return v.setScale(SalesOrderRules.QTY_SCALE, RoundingMode.HALF_UP).toPlainString();
    }

    /** Checker names of a challan's check, for the packing slip. Empty when it was never checked. */
    List<String> checkerNames(UUID tenantId, UUID challanId) {
        return store.findByChallan(tenantId, challanId)
                .map(c -> store.scans(tenantId, c.id()).stream().map(Scan::scannedByName).filter(n -> n != null)
                        .distinct().collect(Collectors.toList()))
                .orElse(List.of());
    }
}
