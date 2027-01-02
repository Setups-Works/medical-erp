package com.setupsworks.marunthagam.modules.purchase.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.identity.api.UserBranches;
import com.setupsworks.marunthagam.modules.purchase.domain.GoodsReceipt;
import com.setupsworks.marunthagam.modules.purchase.domain.GoodsReceiptLine;
import com.setupsworks.marunthagam.modules.purchase.domain.GoodsReceiptRules;
import com.setupsworks.marunthagam.modules.purchase.domain.GoodsReceiptStatus;
import com.setupsworks.marunthagam.modules.purchase.domain.GrnCheck;
import com.setupsworks.marunthagam.modules.purchase.domain.GrnCheckRules.Expected;
import com.setupsworks.marunthagam.modules.purchase.domain.GrnCheckRules.Key;
import com.setupsworks.marunthagam.modules.purchase.domain.GrnCheckRules.Outcome;
import com.setupsworks.marunthagam.modules.purchase.domain.GrnCheckRules.Row;
import com.setupsworks.marunthagam.modules.purchase.domain.GrnCheckRules.Scanned;
import com.setupsworks.marunthagam.modules.purchase.domain.GrnCheckRules;
import com.setupsworks.marunthagam.modules.purchase.domain.GrnCheckScan;
import com.setupsworks.marunthagam.modules.purchase.domain.GrnCheckStatus;
import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseItem;
import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseRack;
import com.setupsworks.marunthagam.modules.purchase.dto.request.GrnCheckScanRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.response.GrnCheckDetailResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.GrnCheckPageResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.GrnCheckRowResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.GrnCheckScanResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.GrnCheckScanResultResponse;
import com.setupsworks.marunthagam.modules.purchase.mapper.GrnCheckMapper;
import com.setupsworks.marunthagam.modules.purchase.repository.GoodsReceiptLineRepository;
import com.setupsworks.marunthagam.modules.purchase.repository.GoodsReceiptRepository;
import com.setupsworks.marunthagam.modules.purchase.repository.GrnCheckRepository;
import com.setupsworks.marunthagam.modules.purchase.repository.GrnCheckScanRepository;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseItemRepository;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseRackRepository;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseStaffRepository;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.data.domain.Limit;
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

    /** Whoever holds the GRN manage permission may remove someone else's scan. */
    private static final String SUPERVISE = "purchase.grn.manage";

    private static final int LIST_MAX = 200;
    private final GrnCheckRepository checks;
    private final GrnCheckScanRepository scanRows;
    private final GoodsReceiptRepository receipts;
    private final GoodsReceiptLineRepository receiptLines;
    private final PurchaseItemRepository items;
    private final PurchaseRackRepository rackRows;
    private final PurchaseStaffRepository staff;
    private final GrnCheckMapper mapper;
    private final UserBranches userBranches;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    GrnCheckService(GrnCheckRepository checks, GrnCheckScanRepository scanRows, GoodsReceiptRepository receipts,
            GoodsReceiptLineRepository receiptLines, PurchaseItemRepository items, PurchaseRackRepository rackRows,
            PurchaseStaffRepository staff, GrnCheckMapper mapper, UserBranches userBranches,
            PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.checks = checks;
        this.scanRows = scanRows;
        this.receipts = receipts;
        this.receiptLines = receiptLines;
        this.items = items;
        this.rackRows = rackRows;
        this.staff = staff;
        this.mapper = mapper;
        this.userBranches = userBranches;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ what the screens receive

    // ------------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public GrnCheckPageResponse list(String status) {
        UUID tenantId = TenantContext.requireTenantId();
        String s = status == null || status.isBlank() ? null : status.trim().toUpperCase(Locale.ROOT);
        if (s != null && !Set.of("OPEN", "COMPLETED").contains(s)) {
            throw new MarunthagamException(ErrorKind.INVALID, "PURCHASE_GRN_CHECK_STATUS_INVALID",
                    "Status must be OPEN or COMPLETED.").setProperty("field", "status");
        }
        return new GrnCheckPageResponse(checks.findNewest(tenantId, s == null ? List.of(GrnCheckStatus.values())
                : List.of(GrnCheckStatus.valueOf(s)), Limit.of(LIST_MAX)).stream().map(mapper::toSummary).toList());
    }

    @Transactional(readOnly = true)
    public GrnCheckDetailResponse get(UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        return detail(tenantId, find(tenantId, id));
    }

    /** The check of a GRN, or 404 when nobody has started one. */
    @Transactional(readOnly = true)
    public GrnCheckDetailResponse forReceipt(UUID receiptId) {
        UUID tenantId = TenantContext.requireTenantId();
        return checks.findByTenantIdAndReceiptId(tenantId, receiptId).map(c -> detail(tenantId, c)).orElseThrow(() ->
                new MarunthagamException(ErrorKind.NOT_FOUND, "PURCHASE_GRN_CHECK_NOT_FOUND",
                        "Nobody has started checking this goods received note."));
    }

    // ------------------------------------------------------------------ writes

    /** Opens the check of a GRN; if one is already open it is returned (so two checkers share it). */
    @Transactional
    public GrnCheckDetailResponse start(UUID receiptId) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        // Two checkers opening it at the same moment wait here, so the second one finds the first one's check.
        GoodsReceipt grn = receipts.findForUpdate(tenantId, receiptId).orElseThrow(() ->
                new MarunthagamException(ErrorKind.NOT_FOUND, "PURCHASE_GRN_NOT_FOUND", "This goods received note doesn't exist."));
        GrnCheck earlier = checks.findByTenantIdAndReceiptId(tenantId, receiptId).orElse(null);
        if (earlier != null) {
            return detail(tenantId, earlier);
        }
        if (grn.getStatus() != GoodsReceiptStatus.DRAFT) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "PURCHASE_GRN_CHECK_NOT_OPEN",
                    "Only a goods received note that is not cancelled can be checked. This one is "
                            + grn.getStatus().name().toLowerCase(Locale.ROOT) + ".");
        }
        requireBranch(tenantId, grn.getBranch().getId());
        GrnCheck check = checks.saveAndFlush(new GrnCheck(tenantId, grn, userId, clock.instant()));
        UUID id = check.getId();
        GrnCheckDetailResponse created = detail(tenantId, check);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.GRN_CHECK, id,
                "Started checking goods received note " + grn.getDocNo())
                .after(Map.of("receiptId", receiptId.toString(), "status", "OPEN")));
        return created;
    }

    @Transactional
    public GrnCheckScanResultResponse scan(UUID id, GrnCheckScanRequest cmd) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        GrnCheck check = forUpdate(tenantId, id);
        requireOpen(check);
        String code = cmd.code() == null ? "" : cmd.code().trim();
        if (code.isEmpty() || code.length() > 48) {
            throw new MarunthagamException(ErrorKind.INVALID, "PURCHASE_GRN_CHECK_CODE_INVALID",
                    "Scan the barcode or type the item code (up to 48 characters).").setProperty("field", "code");
        }
        String batch = cmd.batchNo() == null ? "" : cmd.batchNo().trim();
        if (batch.isEmpty() || batch.length() > GrnCheckRules.BATCH_MAX) {
            throw new MarunthagamException(ErrorKind.INVALID, "PURCHASE_GRN_CHECK_BATCH_INVALID",
                    "Enter the batch number, up to " + GrnCheckRules.BATCH_MAX + " characters.")
                    .setProperty("field", "batchNo");
        }
        String rackCode = cmd.rackCode() == null ? "" : cmd.rackCode().trim().toUpperCase(Locale.ROOT);
        if (rackCode.isEmpty() || rackCode.length() > 20) {
            throw new MarunthagamException(ErrorKind.INVALID, "PURCHASE_GRN_CHECK_RACK_REQUIRED",
                    "Choose the rack these packs go on.").setProperty("field", "rackCode");
        }
        BigDecimal qty = GoodsReceiptRules.qty(cmd.qty() == null || cmd.qty().isBlank() ? "1" : cmd.qty(), "qty");
        if (qty.signum() <= 0) {
            throw new MarunthagamException(ErrorKind.INVALID, "PURCHASE_GRN_QTY_INVALID",
                    "Enter a quantity above 0 and below 100000, with up to 3 decimals.").setProperty("field", "qty");
        }
        PurchaseItem item = items.findIdByCode(tenantId, code).flatMap(i -> items.findByTenantIdAndId(tenantId, i)).orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND,
                "PURCHASE_GRN_CHECK_ITEM_NOT_FOUND", "No medicine has this barcode or code.")
                .setProperty("field", "code"));
        PurchaseRack rack = rackRows.findByTenantIdAndBranchIdAndCodeAndActiveTrue(tenantId, check.getBranchId(), rackCode).orElseThrow(() ->
                new MarunthagamException(ErrorKind.RULE_VIOLATION, "PURCHASE_GRN_CHECK_RACK_UNKNOWN",
                        "Rack " + rackCode + " is not an active rack of this branch.").setProperty("field", "rackCode"));
        UUID scanId = scanRows.save(new GrnCheckScan(check, item, batch, qty, rack, userId, clock.instant())).getId();
        check.scansChanged(userId, clock.instant());
        checks.flush();
        GrnCheckDetailResponse after = detail(tenantId, check);
        Key key = new Key(item.getId(), batch);
        GrnCheckRowResponse row = after.rows().stream()
                .filter(r -> new Key(r.itemId(), r.batchNo()).equals(key)).findFirst().orElseThrow();
        GrnCheckScanResponse scan = after.scans().stream().filter(s -> s.id().equals(scanId)).findFirst().orElseThrow();
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.GRN_CHECK, id,
                "Scanned " + item.getName() + " batch " + batch + " onto rack " + rack.getCode() + " for goods received note "
                        + check.getReceipt().getDocNo())
                .after(Map.of("itemId", item.getId().toString(), "batchNo", batch, "qty", qty(qty), "rack", rack.getCode(),
                        "outcome", row.outcome())));
        return new GrnCheckScanResultResponse(after, scan, row.outcome(), message(row));
    }

    @Transactional
    public GrnCheckDetailResponse removeScan(UUID id, UUID scanId) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        GrnCheck check = forUpdate(tenantId, id);
        requireOpen(check);
        GrnCheckScan scan = scanRows.findByTenantIdAndCheckIdAndId(tenantId, id, scanId).orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND,
                "PURCHASE_GRN_CHECK_SCAN_NOT_FOUND", "This scan doesn't exist."));
        if (!scan.getScannedBy().equals(userId) && !permissions.has(SUPERVISE)) {
            throw new MarunthagamException(ErrorKind.FORBIDDEN, "PURCHASE_GRN_CHECK_SCAN_NOT_YOURS",
                    "Only the person who scanned this, or a manager, can remove it.");
        }
        scanRows.delete(scan);
        check.scansChanged(userId, clock.instant());
        checks.flush();
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.GRN_CHECK, id,
                "Removed a scan of " + scan.getItem().getName() + " from the check of goods received note " + check.getReceipt().getDocNo())
                .before(Map.of("itemId", scan.getItem().getId().toString(), "batchNo", scan.getBatchNo(), "qty", qty(scan.getQty()),
                        "rack", scan.getRack().getCode())));
        return detail(tenantId, find(tenantId, id));
    }

    @Transactional
    public GrnCheckDetailResponse complete(UUID id, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        GrnCheck check = forUpdate(tenantId, id);
        if (version != check.getVersion()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        requireOpen(check);
        receipts.findForUpdate(tenantId, check.getReceipt().getId()); // no edit of the note while its lines are compared
        GrnCheckDetailResponse now = detail(tenantId, check);
        if (!now.allMatch()) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "PURCHASE_GRN_CHECK_MISMATCH",
                    "Some medicines don't match the goods received note. Fix the shortages and extras before completing.");
        }
        check.complete(userId, clock.instant());
        checks.flush();
        GrnCheckDetailResponse after = detail(tenantId, check);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.GRN_CHECK, id,
                "Completed the check of goods received note " + check.getReceipt().getDocNo()).before(Map.of("status", "OPEN"))
                .after(Map.of("status", "COMPLETED", "checkers", String.join(", ", after.checkers()))));
        return after;
    }

    // ------------------------------------------------------------------ helpers

    private void requireBranch(UUID tenantId, UUID branchId) {
        Set<UUID> usable = userBranches.usable(tenantId, TenantContext.userId().orElse(null), List.of(branchId));
        if (!usable.contains(branchId)) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "PURCHASE_GRN_CHECK_BRANCH_INVALID",
                    "This goods received note belongs to a branch you don't work at.");
        }
    }

    private static void requireOpen(GrnCheck c) {
        if (!c.isOpen()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "PURCHASE_GRN_CHECK_CLOSED", "This check is already completed.");
        }
    }

    private GrnCheck find(UUID tenantId, UUID id) {
        return checks.findByTenantIdAndId(tenantId, id).orElseThrow(GrnCheckService::notFound);
    }

    private GrnCheck forUpdate(UUID tenantId, UUID id) {
        return checks.findForUpdate(tenantId, id).orElseThrow(GrnCheckService::notFound);
    }

    private static MarunthagamException notFound() {
        return PurchaseErrors.notFound("PURCHASE_GRN_CHECK_NOT_FOUND", "This GRN check doesn't exist.");
    }

    private GrnCheckDetailResponse detail(UUID tenantId, GrnCheck c) {
        List<GoodsReceiptLine> lines = receiptLines.findLines(tenantId, c.getReceipt().getId());
        List<GrnCheckScan> scans = scanRows.findScans(tenantId, c.getId());
        Map<Key, PurchaseItem> medicines = new LinkedHashMap<>();
        Map<Key, String> batchShown = new LinkedHashMap<>();
        lines.forEach(l -> {
            medicines.put(key(l), l.getItem());
            batchShown.put(key(l), l.getBatchNo());
        });
        scans.forEach(s -> {
            medicines.putIfAbsent(key(s), s.getItem());
            batchShown.putIfAbsent(key(s), s.getBatchNo());
        });
        List<Row> rows = GrnCheckRules.reconcile(
                lines.stream().map(l -> new Expected(key(l),
                        GrnCheckRules.toShelve(l.getReceivedQty(), l.getFreeQty(), l.getDamagedQty()))).toList(),
                scans.stream().map(s -> new Scanned(key(s), s.getQty())).toList());
        List<GrnCheckRowResponse> views = rows.stream().map(r -> mapper.toRow(r, medicines.get(r.key()),
                batchShown.get(r.key()), scans.stream().filter(s -> key(s).equals(r.key()))
                        .map(s -> s.getRack().getCode()).distinct().toList())).toList();
        Map<UUID, String> names = names(tenantId, c, scans);
        return mapper.toDetail(c, names.get(c.getCompletedBy()), GrnCheckRules.allMatch(rows),
                scans.stream().map(s -> names.get(s.getScannedBy())).filter(Objects::nonNull).distinct().toList(),
                views, scans.stream().map(s -> mapper.toScan(s, names.get(s.getScannedBy()))).toList(),
                c.isOpen() ? rackRows.findByTenantIdAndBranchIdAndActiveTrueOrderByCode(tenantId, c.getBranchId())
                        .stream().map(mapper::toRack).toList() : List.of());
    }

    private Map<UUID, String> names(UUID tenantId, GrnCheck c, List<GrnCheckScan> scans) {
        Set<UUID> ids = scans.stream().map(GrnCheckScan::getScannedBy).collect(Collectors.toCollection(HashSet::new));
        if (c.getCompletedBy() != null) {
            ids.add(c.getCompletedBy());
        }
        Map<UUID, String> names = new HashMap<>();
        staff.findByTenantIdAndIdIn(tenantId, ids).forEach(p -> names.put(p.getId(), p.getFullName()));
        return names;
    }

    private static Key key(GoodsReceiptLine l) {
        return new Key(l.getItem().getId(), l.getBatchNo());
    }

    private static Key key(GrnCheckScan s) {
        return new Key(s.getItem().getId(), s.getBatchNo());
    }
    private static String message(GrnCheckRowResponse r) {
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
