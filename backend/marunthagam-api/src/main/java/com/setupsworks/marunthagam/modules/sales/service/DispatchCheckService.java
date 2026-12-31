package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.sales.domain.DeliveryChallan;
import com.setupsworks.marunthagam.modules.sales.domain.DeliveryChallanLine;
import com.setupsworks.marunthagam.modules.sales.domain.DeliveryChallanStatus;
import com.setupsworks.marunthagam.modules.sales.domain.DispatchCheck;
import com.setupsworks.marunthagam.modules.sales.domain.DispatchCheckRules;
import com.setupsworks.marunthagam.modules.sales.domain.DispatchCheckRules.Expected;
import com.setupsworks.marunthagam.modules.sales.domain.DispatchCheckRules.Outcome;
import com.setupsworks.marunthagam.modules.sales.domain.DispatchCheckRules.Row;
import com.setupsworks.marunthagam.modules.sales.domain.DispatchCheckRules.Scanned;
import com.setupsworks.marunthagam.modules.sales.domain.DispatchCheckScan;
import com.setupsworks.marunthagam.modules.sales.domain.SalesOrderRules;
import com.setupsworks.marunthagam.modules.sales.dto.request.DispatchCheckScanRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.DispatchCheckPageResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.DispatchCheckResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.DispatchCheckRowResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.DispatchCheckScanResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.DispatchCheckScanResultResponse;
import com.setupsworks.marunthagam.modules.sales.mapper.DispatchCheckMapper;
import com.setupsworks.marunthagam.modules.sales.mapper.SalesText;
import com.setupsworks.marunthagam.modules.sales.repository.DeliveryChallanRepository;
import com.setupsworks.marunthagam.modules.sales.repository.DispatchCheckRepository;
import com.setupsworks.marunthagam.modules.sales.repository.DispatchCheckRepository.CheckRow;
import com.setupsworks.marunthagam.modules.sales.repository.DispatchCheckScanRepository;
import com.setupsworks.marunthagam.modules.sales.repository.DispatchCheckScanRepository.ScanRow;
import com.setupsworks.marunthagam.modules.sales.repository.DispatchCheckScanRepository.ScannedItem;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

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

    private static final int SHOWN = 200;

    private final DispatchCheckRepository checks;
    private final DispatchCheckScanRepository scans;
    private final DispatchCheckMapper mapper;
    private final DeliveryChallanRepository challans;
    private final BranchAccess branchAccess;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    DispatchCheckService(DispatchCheckRepository checks, DispatchCheckScanRepository scans, DispatchCheckMapper mapper,
            DeliveryChallanRepository challans, BranchAccess branchAccess, PermissionChecker permissions, AuditRecorder audit,
            Clock clock) {
        this.checks = checks;
        this.scans = scans;
        this.mapper = mapper;
        this.challans = challans;
        this.branchAccess = branchAccess;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public DispatchCheckPageResponse list(String status) {
        UUID tenantId = TenantContext.requireTenantId();
        String s = status == null || status.isBlank() ? null : status.trim().toUpperCase();
        if (s != null && !Set.of("OPEN", "COMPLETED").contains(s)) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_DISPATCH_CHECK_STATUS_INVALID",
                    "Status must be OPEN or COMPLETED.").setProperty("field", "status");
        }
        return new DispatchCheckPageResponse(checks.findRows(tenantId, s == null ? List.of("OPEN", "COMPLETED") : List.of(s), SHOWN)
                .stream().map(mapper::toSummary).toList());
    }

    @Transactional(readOnly = true)
    public DispatchCheckResponse get(UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        return detail(tenantId, id);
    }

    /** The check of a challan, or empty when nobody has started one. */
    @Transactional(readOnly = true)
    public DispatchCheckResponse forChallan(UUID challanId) {
        UUID tenantId = TenantContext.requireTenantId();
        return checks.findRowOfChallan(tenantId, challanId).map(c -> detail(tenantId, c)).orElseThrow(() ->
                new MarunthagamException(ErrorKind.NOT_FOUND, "SALES_DISPATCH_CHECK_NOT_FOUND",
                        "Nobody has started checking this challan."));
    }

    // ------------------------------------------------------------------ writes

    /** Opens the check of a packed challan; if one is already open it is returned (so two checkers share it). */
    @Transactional
    public DispatchCheckResponse start(UUID challanId) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        CheckRow earlier = checks.findRowOfChallan(tenantId, challanId).orElse(null);
        if (earlier != null) {
            return detail(tenantId, earlier);
        }
        DeliveryChallan challan = challans.findForUpdate(tenantId, challanId).orElseThrow(() ->
                new MarunthagamException(ErrorKind.NOT_FOUND, "SALES_CHALLAN_NOT_FOUND", "This delivery challan doesn't exist."));
        // The challan is held now: another checker may have opened the check a moment before.
        CheckRow meanwhile = checks.findRowOfChallan(tenantId, challanId).orElse(null);
        if (meanwhile != null) {
            return detail(tenantId, meanwhile);
        }
        if (challan.getStatus() != DeliveryChallanStatus.PACKED) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "SALES_DISPATCH_CHECK_NOT_PACKED",
                    "Only a packed challan can be checked. This one is " + challan.getStatus().name().toLowerCase(Locale.ROOT) + ".");
        }
        requireBranch(tenantId, challan.getBranchId());
        UUID id = checks.saveAndFlush(new DispatchCheck(tenantId, challan.getBranchId(), challanId, userId, clock.instant())).getId();
        DispatchCheckResponse created = detail(tenantId, id);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.DISPATCH_CHECK, id,
                "Started checking delivery challan " + challan.getDocNo())
                .after(Map.of("challanId", challanId.toString(), "status", "OPEN")));
        return created;
    }

    @Transactional
    public DispatchCheckScanResultResponse scan(UUID id, DispatchCheckScanRequest cmd) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        DispatchCheck check = hold(tenantId, id);
        requireOpen(check);
        String code = cmd.code() == null ? "" : cmd.code().trim();
        if (code.isEmpty() || code.length() > 48) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_DISPATCH_CHECK_CODE_INVALID",
                    "Scan the barcode or type the item code (up to 48 characters).").setProperty("field", "code");
        }
        String batch = cmd.batchNo() == null ? "" : cmd.batchNo().trim();
        if (batch.isEmpty() || batch.length() > DispatchCheckRules.BATCH_MAX) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_DISPATCH_CHECK_BATCH_INVALID",
                    "Enter the batch number, up to " + DispatchCheckRules.BATCH_MAX + " characters.")
                    .setProperty("field", "batchNo");
        }
        BigDecimal qty = SalesOrderRules.qty(cmd.qty() == null || cmd.qty().isBlank() ? "1" : cmd.qty(), "qty");
        ScannedItem item = scans.findItem(tenantId, code).orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND,
                "SALES_DISPATCH_CHECK_ITEM_NOT_FOUND", "No medicine has this barcode or code.")
                .setProperty("field", "code"));
        if (!scans.batchExists(tenantId, check.getBranchId(), item.getId(), batch)) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "SALES_DISPATCH_CHECK_BATCH_UNKNOWN",
                    item.getName() + " has no batch " + batch + " at this branch. Check the batch number on the strip.")
                    .setProperty("field", "batchNo");
        }
        DispatchCheckScan made = scans.save(new DispatchCheckScan(check, item.getId(), batch, qty, userId, clock.instant()));
        check.scansChanged(userId, clock.instant());
        checks.flush();
        DispatchCheckResponse after = detail(tenantId, id);
        DispatchCheckRowResponse row = after.rows().stream().filter(r -> r.itemId().equals(item.getId())).findFirst().orElseThrow();
        DispatchCheckScanResponse scan = after.scans().stream().filter(s -> s.id().equals(made.getId())).findFirst().orElseThrow();
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.DISPATCH_CHECK, id,
                "Scanned " + item.getName() + " batch " + batch + " for challan " + after.challanNo())
                .after(Map.of("itemId", item.getId().toString(), "batchNo", batch, "qty", qty(qty), "outcome", row.outcome())));
        return new DispatchCheckScanResultResponse(after, scan, row.outcome(), message(row));
    }

    @Transactional
    public DispatchCheckResponse removeScan(UUID id, UUID scanId) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        DispatchCheck check = hold(tenantId, id);
        requireOpen(check);
        ScanRow scan = scans.findRows(tenantId, id).stream().filter(x -> x.getId().equals(scanId)).findFirst()
                .orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND, "SALES_DISPATCH_CHECK_SCAN_NOT_FOUND",
                        "This scan doesn't exist."));
        if (!scan.getScannedBy().equals(userId) && !permissions.has(SUPERVISE)) {
            throw new MarunthagamException(ErrorKind.FORBIDDEN, "SALES_DISPATCH_CHECK_SCAN_NOT_YOURS",
                    "Only the person who scanned this, or a manager, can remove it.");
        }
        scans.remove(tenantId, scanId);
        check.scansChanged(userId, clock.instant());
        checks.flush();
        DispatchCheckResponse after = detail(tenantId, id);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.DISPATCH_CHECK, id,
                "Removed a scan of " + scan.getItemName() + " from the check of challan " + after.challanNo())
                .before(Map.of("itemId", scan.getItemId().toString(), "batchNo", scan.getBatchNo(), "qty", qty(scan.getQty()))));
        return after;
    }

    @Transactional
    public DispatchCheckResponse complete(UUID id, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        DispatchCheck check = hold(tenantId, id);
        if (check.getVersion() != version) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        requireOpen(check);
        DispatchCheckResponse now = detail(tenantId, id);
        if (!now.allMatch()) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "SALES_DISPATCH_CHECK_MISMATCH",
                    "Some medicines don't match the challan. Fix the shortages and extras before completing.");
        }
        check.complete(userId, clock.instant());
        checks.flush();
        DispatchCheckResponse after = detail(tenantId, id);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.DISPATCH_CHECK, id,
                "Completed the check of challan " + after.challanNo()).before(Map.of("status", "OPEN"))
                .after(Map.of("status", "COMPLETED", "checkers", String.join(", ", after.checkers()))));
        return after;
    }

    // ------------------------------------------------------------------ helpers

    private void requireBranch(UUID tenantId, UUID branchId) {
        Set<UUID> usable = branchAccess.usable(tenantId, TenantContext.userId().orElse(null), List.of(branchId));
        if (!usable.contains(branchId)) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "SALES_DISPATCH_CHECK_BRANCH_INVALID",
                    "This challan belongs to a branch you don't work at.");
        }
    }

    private static void requireOpen(DispatchCheck c) {
        if (c.getStatus() != DispatchCheck.Status.OPEN) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "SALES_DISPATCH_CHECK_CLOSED",
                    "This check is already completed.");
        }
    }

    private DispatchCheck hold(UUID tenantId, UUID id) {
        return checks.findForUpdate(tenantId, id).orElseThrow(DispatchCheckService::notFound);
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "SALES_DISPATCH_CHECK_NOT_FOUND", "This dispatch check doesn't exist.");
    }

    private DispatchCheckResponse detail(UUID tenantId, UUID id) {
        return detail(tenantId, checks.findRow(tenantId, id).orElseThrow(DispatchCheckService::notFound));
    }

    private DispatchCheckResponse detail(UUID tenantId, CheckRow c) {
        List<DeliveryChallanLine> lines = challans.findByTenantIdAndId(tenantId, c.getChallanId()).orElseThrow(DispatchCheckService::notFound).getLines();
        List<ScanRow> scanned = scans.findRows(tenantId, c.getId());
        Map<UUID, String[]> names = new LinkedHashMap<>();
        lines.forEach(l -> names.put(l.getItemId(), new String[] {l.getItemCode(), l.getItemName()}));
        scanned.forEach(s -> names.putIfAbsent(s.getItemId(), new String[] {s.getItemCode(), s.getItemName()}));
        // The same medicine may sit on two order lines of one challan: its expected quantity is their sum.
        Map<UUID, BigDecimal> expected = new LinkedHashMap<>();
        lines.forEach(l -> expected.merge(l.getItemId(), l.getPieces(), BigDecimal::add));
        List<Row> rows = DispatchCheckRules.reconcile(
                expected.entrySet().stream().map(e -> new Expected(e.getKey(), e.getValue())).toList(),
                scanned.stream().map(s -> new Scanned(s.getItemId(), s.getQty())).toList());
        List<DispatchCheckRowResponse> views = rows.stream().map(r -> new DispatchCheckRowResponse(r.itemId(), names.get(r.itemId())[0],
                names.get(r.itemId())[1], qty(r.expected()), qty(r.scanned()), r.outcome().name())).toList();
        List<String> checkers = scanned.stream().map(ScanRow::getScannedByName).filter(n -> n != null).distinct().toList();
        List<DispatchCheckScanResponse> scanViews = scanned.stream().map(mapper::toScan).toList();
        return new DispatchCheckResponse(c.getId(), c.getChallanId(), c.getChallanNo(), c.getChallanStatus(), c.getCustomerName(), c.getStatus(),
                c.getStartedAt(), c.getCompletedAt(), c.getCompletedByName(), c.getVersion(), DispatchCheckRules.allMatch(rows),
                checkers, views, scanViews);
    }

    private static String message(DispatchCheckRowResponse r) {
        return switch (Outcome.valueOf(r.outcome())) {
            case MATCH -> r.itemName() + " matches the challan (" + r.scanned() + ").";
            case SHORT -> r.itemName() + ": " + r.scanned() + " of " + r.expected() + " scanned so far.";
            case OVER -> r.itemName() + ": " + r.scanned() + " scanned but the challan has " + r.expected() + ".";
            case UNEXPECTED -> r.itemName() + " is not on this challan. Remove the scan.";
        };
    }

    private static String qty(BigDecimal v) {
        return SalesText.quantity(v);
    }

    /** Checker names of a challan's check, for the packing slip. Empty when it was never checked. */
    List<String> checkerNames(UUID tenantId, UUID challanId) {
        return checks.findRowOfChallan(tenantId, challanId)
                .map(c -> scans.findRows(tenantId, c.getId()).stream().map(ScanRow::getScannedByName).filter(n -> n != null)
                        .distinct().collect(Collectors.toList()))
                .orElse(List.of());
    }
}
