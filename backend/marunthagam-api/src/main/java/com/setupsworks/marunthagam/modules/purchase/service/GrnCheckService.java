package com.setupsworks.marunthagam.modules.purchase.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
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
import com.setupsworks.marunthagam.modules.identity.api.UserBranches;
import com.setupsworks.marunthagam.modules.purchase.domain.GoodsReceiptRules;
import com.setupsworks.marunthagam.modules.purchase.domain.GrnCheckRules;
import com.setupsworks.marunthagam.modules.purchase.domain.GrnCheckRules.Expected;
import com.setupsworks.marunthagam.modules.purchase.domain.GrnCheckRules.Key;
import com.setupsworks.marunthagam.modules.purchase.domain.GrnCheckRules.Outcome;
import com.setupsworks.marunthagam.modules.purchase.domain.GrnCheckRules.Row;
import com.setupsworks.marunthagam.modules.purchase.domain.GrnCheckRules.Scanned;
import com.setupsworks.marunthagam.modules.purchase.repository.GoodsReceiptStore;
import com.setupsworks.marunthagam.modules.purchase.repository.GrnCheckStore;
import com.setupsworks.marunthagam.modules.purchase.repository.GrnCheckStore.Check;
import com.setupsworks.marunthagam.modules.purchase.repository.GrnCheckStore.ItemRef;
import com.setupsworks.marunthagam.modules.purchase.repository.GrnCheckStore.RackRef;
import com.setupsworks.marunthagam.modules.purchase.repository.GrnCheckStore.Scan;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * GRN check-in (WHS-19, the inward half of dispatch checking): scan every medicine and batch of a goods received note
 * and say which rack it goes on. Reading needs {@code purchase.grn-check.view}; everything that changes a check needs
 * {@code purchase.grn-check.manage}. Tenant from the token only.
 *
 * <p>Rules this task set itself (⚠ Prakalya to confirm; also in the module AGENTS.md):
 * <ul>
 * <li>One check per GRN, opened on a DRAFT (not cancelled) GRN at a branch the person works at. Several people scan
 * into it at the same time; each scan keeps who made it.</li>
 * <li>A scan is a barcode (or item code), the batch number, a quantity (1 by default) and the code of an active rack of
 * the GRN's branch. Pieces expected per medicine and batch = received + free - damaged.</li>
 * <li>Mismatch alerts: SHORT, OVER, or UNEXPECTED (a medicine or batch that is not on the GRN, saved so the alert is
 * visible, but it blocks completing until removed). A scan can be removed, by whoever made it or by a manager, only
 * while the check is open.</li>
 * <li>A check is COMPLETED only when every line matches; it can't be reopened. Completing records where the goods were
 * put; it does not post stock (a GRN is a record only).</li>
 * </ul>
 */
@Service
public class GrnCheckService {

    public static final String VIEW = "purchase.grn-check.view";
    public static final String MANAGE = "purchase.grn-check.manage";
    /** Whoever holds the GRN manage permission may remove someone else's scan. */
    private static final String SUPERVISE = GoodsReceiptService.MANAGE;

    private final GrnCheckStore store;
    private final GoodsReceiptStore receipts;
    private final UserBranches userBranches;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    GrnCheckService(GrnCheckStore store, GoodsReceiptStore receipts, UserBranches userBranches,
            PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.receipts = receipts;
        this.userBranches = userBranches;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ what the screens receive

    @Schema(name = "GrnCheckSummary")
    public record Summary(UUID id, UUID receiptId, String receiptNo, String supplierName, String status,
            Instant startedAt, Instant completedAt, long version) {
    }

    @Schema(name = "GrnCheckRow")
    public record RowView(UUID itemId, String itemCode, String itemName, String batchNo, String expected,
            String scanned, String outcome, List<String> racks) {
    }

    @Schema(name = "GrnCheckScan")
    public record ScanView(UUID id, UUID itemId, String itemCode, String itemName, String batchNo, String qty,
            UUID rackId, String rackCode, UUID scannedBy, String scannedByName, Instant scannedAt) {
    }

    @Schema(name = "GrnCheckRack")
    public record RackOption(UUID id, String code, String name) {
    }

    @Schema(name = "GrnCheckDetail")
    public record Detail(UUID id, UUID receiptId, String receiptNo, String receiptStatus, String supplierName,
            String status, Instant startedAt, Instant completedAt, String completedByName, long version,
            boolean allMatch, List<String> checkers, List<RowView> rows, List<ScanView> scans,
            List<RackOption> racks) {
    }

    @Schema(name = "GrnCheckScanResult")
    public record ScanResult(Detail check, ScanView scan, String outcome, String message) {
    }

    @Schema(name = "GrnCheckPage")
    public record ListPage(List<Summary> items) {
    }

    public record NewScan(String code, String batchNo, String qty, String rackCode) {
    }

    // ------------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public ListPage list(String status) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String s = status == null || status.isBlank() ? null : status.trim().toUpperCase(Locale.ROOT);
        if (s != null && !Set.of("OPEN", "COMPLETED").contains(s)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PURCHASE_GRN_CHECK_STATUS_INVALID",
                    "Status must be OPEN or COMPLETED.").setProperty("field", "status");
        }
        return new ListPage(store.list(tenantId, s, 200).stream()
                .map(c -> new Summary(c.id(), c.receiptId(), c.receiptNo(), c.supplierName(), c.status(), c.startedAt(),
                        c.completedAt(), c.version())).toList());
    }

    @Transactional(readOnly = true)
    public Detail get(UUID id) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        return detail(tenantId, find(tenantId, id, false));
    }

    /** The check of a GRN, or 404 when nobody has started one. */
    @Transactional(readOnly = true)
    public Detail forReceipt(UUID receiptId) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        return store.findByReceipt(tenantId, receiptId).map(c -> detail(tenantId, c)).orElseThrow(() ->
                new MarunthagamException(HttpStatus.NOT_FOUND, "PURCHASE_GRN_CHECK_NOT_FOUND",
                        "Nobody has started checking this goods received note."));
    }

    // ------------------------------------------------------------------ writes

    /** Opens the check of a GRN; if one is already open it is returned (so two checkers share it). */
    @Transactional
    public Detail start(UUID receiptId) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        Check earlier = store.findByReceipt(tenantId, receiptId).orElse(null);
        if (earlier != null) {
            return detail(tenantId, earlier);
        }
        GoodsReceiptStore.Header grn = receipts.find(tenantId, receiptId, true).orElseThrow(() ->
                new MarunthagamException(HttpStatus.NOT_FOUND, "PURCHASE_GRN_NOT_FOUND", "This goods received note doesn't exist."));
        if (!"DRAFT".equals(grn.status())) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "PURCHASE_GRN_CHECK_NOT_OPEN",
                    "Only a goods received note that is not cancelled can be checked. This one is "
                            + grn.status().toLowerCase(Locale.ROOT) + ".");
        }
        requireBranch(tenantId, grn.branchId());
        UUID id;
        try {
            id = store.insert(tenantId, grn.branchId(), receiptId, userId, clock.instant());
        } catch (DuplicateKeyException e) { // another checker opened it at the same moment
            return detail(tenantId, store.findByReceipt(tenantId, receiptId).orElseThrow(() -> e));
        }
        Detail created = detail(tenantId, find(tenantId, id, false));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.GRN_CHECK, id,
                "Started checking goods received note " + grn.docNo())
                .after(Map.of("receiptId", receiptId.toString(), "status", "OPEN")));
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
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PURCHASE_GRN_CHECK_CODE_INVALID",
                    "Scan the barcode or type the item code (up to 48 characters).").setProperty("field", "code");
        }
        String batch = cmd.batchNo() == null ? "" : cmd.batchNo().trim();
        if (batch.isEmpty() || batch.length() > GrnCheckRules.BATCH_MAX) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PURCHASE_GRN_CHECK_BATCH_INVALID",
                    "Enter the batch number, up to " + GrnCheckRules.BATCH_MAX + " characters.")
                    .setProperty("field", "batchNo");
        }
        String rackCode = cmd.rackCode() == null ? "" : cmd.rackCode().trim().toUpperCase(Locale.ROOT);
        if (rackCode.isEmpty() || rackCode.length() > 20) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PURCHASE_GRN_CHECK_RACK_REQUIRED",
                    "Choose the rack these packs go on.").setProperty("field", "rackCode");
        }
        BigDecimal qty = GoodsReceiptRules.qty(cmd.qty() == null || cmd.qty().isBlank() ? "1" : cmd.qty(), "qty");
        if (qty.signum() <= 0) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PURCHASE_GRN_QTY_INVALID",
                    "Enter a quantity above 0 and below 100000, with up to 3 decimals.").setProperty("field", "qty");
        }
        ItemRef item = store.itemByCode(tenantId, code).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "PURCHASE_GRN_CHECK_ITEM_NOT_FOUND", "No medicine has this barcode or code.")
                .setProperty("field", "code"));
        RackRef rack = store.activeRackByCode(tenantId, check.branchId(), rackCode).orElseThrow(() ->
                new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "PURCHASE_GRN_CHECK_RACK_UNKNOWN",
                        "Rack " + rackCode + " is not an active rack of this branch.").setProperty("field", "rackCode"));
        UUID scanId = store.insertScan(tenantId, check.branchId(), id, item.id(), batch, qty, rack.id(), userId,
                clock.instant());
        store.touch(tenantId, id, userId, clock.instant());
        Detail after = detail(tenantId, find(tenantId, id, false));
        Key key = new Key(item.id(), batch);
        RowView row = after.rows().stream()
                .filter(r -> new Key(r.itemId(), r.batchNo()).equals(key)).findFirst().orElseThrow();
        ScanView scan = after.scans().stream().filter(s -> s.id().equals(scanId)).findFirst().orElseThrow();
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.GRN_CHECK, id,
                "Scanned " + item.name() + " batch " + batch + " onto rack " + rack.code() + " for goods received note "
                        + check.receiptNo())
                .after(Map.of("itemId", item.id().toString(), "batchNo", batch, "qty", qty(qty), "rack", rack.code(),
                        "outcome", row.outcome())));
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
                "PURCHASE_GRN_CHECK_SCAN_NOT_FOUND", "This scan doesn't exist."));
        if (!scan.scannedBy().equals(userId) && !permissions.has(SUPERVISE)) {
            throw new MarunthagamException(HttpStatus.FORBIDDEN, "PURCHASE_GRN_CHECK_SCAN_NOT_YOURS",
                    "Only the person who scanned this, or a manager, can remove it.");
        }
        store.deleteScan(tenantId, scanId);
        store.touch(tenantId, id, userId, clock.instant());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.GRN_CHECK, id,
                "Removed a scan of " + scan.itemName() + " from the check of goods received note " + check.receiptNo())
                .before(Map.of("itemId", scan.itemId().toString(), "batchNo", scan.batchNo(), "qty", qty(scan.qty()),
                        "rack", scan.rackCode())));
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
        receipts.find(tenantId, check.receiptId(), true); // no edit of the note while its lines are compared
        Detail now = detail(tenantId, check);
        if (!now.allMatch()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "PURCHASE_GRN_CHECK_MISMATCH",
                    "Some medicines don't match the goods received note. Fix the shortages and extras before completing.");
        }
        store.markCompleted(tenantId, id, userId, clock.instant());
        Detail after = detail(tenantId, find(tenantId, id, false));
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.GRN_CHECK, id,
                "Completed the check of goods received note " + check.receiptNo()).before(Map.of("status", "OPEN"))
                .after(Map.of("status", "COMPLETED", "checkers", String.join(", ", after.checkers()))));
        return after;
    }

    // ------------------------------------------------------------------ helpers

    private void requireBranch(UUID tenantId, UUID branchId) {
        Set<UUID> usable = userBranches.usable(tenantId, TenantContext.userId().orElse(null), List.of(branchId));
        if (!usable.contains(branchId)) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "PURCHASE_GRN_CHECK_BRANCH_INVALID",
                    "This goods received note belongs to a branch you don't work at.");
        }
    }

    private static void requireOpen(Check c) {
        if (!"OPEN".equals(c.status())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PURCHASE_GRN_CHECK_CLOSED", "This check is already completed.");
        }
    }

    private Check find(UUID tenantId, UUID id, boolean forUpdate) {
        return store.find(tenantId, id, forUpdate).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "PURCHASE_GRN_CHECK_NOT_FOUND", "This GRN check doesn't exist."));
    }

    private Detail detail(UUID tenantId, Check c) {
        List<GoodsReceiptStore.Line> lines = receipts.lines(tenantId, c.receiptId());
        List<Scan> scans = store.scans(tenantId, c.id());
        Map<Key, String[]> names = new LinkedHashMap<>();
        Map<Key, String> batchShown = new LinkedHashMap<>();
        lines.forEach(l -> {
            Key k = new Key(l.itemId(), l.batchNo());
            names.put(k, new String[] {l.itemCode(), l.itemName()});
            batchShown.put(k, l.batchNo());
        });
        scans.forEach(s -> {
            Key k = new Key(s.itemId(), s.batchNo());
            names.putIfAbsent(k, new String[] {s.itemCode(), s.itemName()});
            batchShown.putIfAbsent(k, s.batchNo());
        });
        List<Expected> expected = lines.stream().map(l -> new Expected(new Key(l.itemId(), l.batchNo()),
                GrnCheckRules.toShelve(l.receivedQty(), l.freeQty(), l.damagedQty()))).toList();
        List<Row> rows = GrnCheckRules.reconcile(expected,
                scans.stream().map(s -> new Scanned(new Key(s.itemId(), s.batchNo()), s.qty())).toList());
        List<RowView> views = rows.stream().map(r -> {
            Set<String> racks = new LinkedHashSet<>();
            scans.stream().filter(s -> new Key(s.itemId(), s.batchNo()).equals(r.key())).forEach(s -> racks.add(s.rackCode()));
            String[] n = names.get(r.key());
            return new RowView(r.key().itemId(), n[0], n[1], batchShown.get(r.key()), qty(r.expected()),
                    qty(r.scanned()), r.outcome().name(), List.copyOf(racks));
        }).toList();
        List<String> checkers = scans.stream().map(Scan::scannedByName).filter(n -> n != null).distinct().toList();
        List<ScanView> scanViews = scans.stream().map(s -> new ScanView(s.id(), s.itemId(), s.itemCode(), s.itemName(),
                s.batchNo(), qty(s.qty()), s.rackId(), s.rackCode(), s.scannedBy(), s.scannedByName(), s.scannedAt()))
                .toList();
        List<RackOption> racks = "OPEN".equals(c.status())
                ? store.activeRacks(tenantId, c.branchId()).stream().map(r -> new RackOption(r.id(), r.code(), r.name())).toList()
                : List.of();
        return new Detail(c.id(), c.receiptId(), c.receiptNo(), c.receiptStatus(), c.supplierName(), c.status(),
                c.startedAt(), c.completedAt(), c.completedByName(), c.version(), GrnCheckRules.allMatch(rows),
                checkers, views, scanViews, racks);
    }

    private static String message(RowView r) {
        return switch (Outcome.valueOf(r.outcome())) {
            case MATCH -> r.itemName() + " batch " + r.batchNo() + " matches the note (" + r.scanned() + ").";
            case SHORT -> r.itemName() + " batch " + r.batchNo() + ": " + r.scanned() + " of " + r.expected()
                    + " scanned so far.";
            case OVER -> r.itemName() + " batch " + r.batchNo() + ": " + r.scanned() + " scanned but the note has "
                    + r.expected() + ".";
            case UNEXPECTED -> r.itemName() + " batch " + r.batchNo() + " is not on this note. Remove the scan.";
        };
    }

    private static String qty(BigDecimal v) {
        return v.setScale(GoodsReceiptRules.QTY_SCALE, RoundingMode.HALF_UP).toPlainString();
    }
}
