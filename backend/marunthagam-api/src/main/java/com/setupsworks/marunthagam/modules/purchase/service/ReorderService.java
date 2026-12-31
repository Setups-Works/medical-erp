package com.setupsworks.marunthagam.modules.purchase.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import com.setupsworks.marunthagam.common.export.ReportExporter;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.inventory.api.Reorder;
import com.setupsworks.marunthagam.modules.inventory.api.ReorderFacts;
import com.setupsworks.marunthagam.modules.inventory.api.ReorderFacts.ItemStock;
import com.setupsworks.marunthagam.modules.inventory.api.UnitsSold;
import com.setupsworks.marunthagam.modules.purchase.repository.ReorderQueries;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reorder management (/inventory/reorder): what to order in a branch (PUR-11, CALCULATIONS.md section 17), the min and
 * max computed from recent sales (PUR-17) and the short book (MKT-01). Suggestions are computed on each read; nothing
 * is ordered by itself.
 *
 * <p>Builder's choices, Prakalya to confirm: the level's minimum is the safety stock; stock is ordered up to the level's
 * maximum, else reorder point + reorder quantity, else reorder point + the cover days of sales; lead time is one
 * setting for all suppliers (no per-item lead time yet); draft purchase orders count as on order; nothing is reserved.
 * Expiry risk and sales forecasting (RPT-12) are not part of the figures.
 */
@Service
public class ReorderService {

    public static final String VIEW = "purchase.reorder.view";
    public static final String MANAGE = "purchase.reorder.manage";

    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");
    private static final Pattern QTY = Pattern.compile("^\\d{1,10}(\\.\\d{1,3})?$");
    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");

    private final ReorderQueries queries;
    private final ReorderFacts stock;
    private final UnitsSold sales;
    private final PurchaseOrderService orders;
    private final SettingsFacade settings;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;
    private final ReportExporter exporter;

    ReorderService(ReorderQueries queries, ReorderFacts stock, UnitsSold sales, PurchaseOrderService orders,
            SettingsFacade settings, PermissionChecker permissions, AuditRecorder audit, Clock clock,
            ReportExporter exporter) {
        this.queries = queries;
        this.stock = stock;
        this.sales = sales;
        this.orders = orders;
        this.settings = settings;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
        this.exporter = exporter;
    }

    public record ReorderBranch(UUID id, String name) {
    }

    /** Quantities and rates are decimal strings; a null means "not known", never zero. */
    public record ReorderRow(UUID itemId, String itemCode, String itemName, String onHand, String onOrder,
            String minQty, String maxQty, String soldQty, String avgDailySale, String reorderPoint, String computedMin,
            String computedMax, String suggestedQty, UUID supplierId, String supplierName, String rate,
            UUID shortBookId, long shortBookVersion, List<String> reasons) {
    }

    public record ReorderSuggestions(List<ReorderBranch> branches, UUID branchId, int velocityDays, int leadTimeDays,
            int coverDays, boolean canManage, List<ReorderRow> rows) {
    }

    public record ShortBookEntry(UUID id, UUID itemId, String itemCode, String itemName, String qty, String note,
            String status, UUID purchaseOrderId, java.time.Instant createdAt, long version) {
    }

    public record ShortBook(List<ShortBookEntry> items) {
    }

    /** The suggestions of one branch as a file (the reorder report); the same figures and permission as the screen. */
    public long export(UUID wantedBranch, ReportExporter.Sink sink) {
        permissions.require(VIEW);
        List<ReorderRow> rows = suggestions(wantedBranch).rows();
        return exporter.export(new ReportExporter.Export(VIEW, "reorder", "the reorder report",
                List.of("Code", "Medicine", "On hand", "On order", "Reorder point", "Average daily sale",
                        "Suggested quantity", "Supplier"),
                () -> rows.size(),
                (offset, limit) -> rows.stream().skip(offset).limit(limit).map(r -> {
                    List<String> cells = new ArrayList<>();
                    for (String v : new String[] { r.itemCode(), r.itemName(), r.onHand(), r.onOrder(),
                            r.reorderPoint(), r.avgDailySale(), r.suggestedQty(), r.supplierName() }) {
                        cells.add(v == null ? "" : v);
                    }
                    return (List<String>) cells;
                }).toList(),
                java.util.Map.of()), sink);
    }

    @Transactional(readOnly = true)
    public ReorderSuggestions suggestions(UUID wantedBranch) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        var usable = orders.usableBranches(tenantId);
        List<ReorderBranch> branches = usable.stream().map(b -> new ReorderBranch(b.id(), b.name())).toList();
        int days = settings.number("reorder.velocity_days");
        int lead = settings.number("reorder.lead_time_days");
        int cover = settings.number("reorder.cover_days");
        UUID branchId = branch(branches, wantedBranch);
        if (branchId == null) {
            return new ReorderSuggestions(branches, null, days, lead, cover, permissions.has(MANAGE), List.of());
        }
        LocalDate today = LocalDate.now(clock.withZone(BUSINESS_ZONE));
        Map<UUID, ItemStock> stocks = stock.stockAndLevels(tenantId, branchId, today);
        Map<UUID, BigDecimal> sold = sales.unitsSold(tenantId, branchId, today.minusDays(days - 1L), today);
        Map<UUID, ReorderQueries.Entry> wanted = new LinkedHashMap<>();
        queries.entries(tenantId, branchId, "OPEN").forEach(e -> wanted.put(e.itemId(), e));
        Map<UUID, BigDecimal> onOrder = queries.onOrder(tenantId, branchId);

        Set<UUID> ids = new HashSet<>(stocks.keySet());
        ids.addAll(sold.keySet());
        ids.addAll(wanted.keySet());
        var items = queries.orderable(tenantId, ids);
        var suppliers = queries.suppliers(tenantId, items.keySet());

        List<ReorderRow> rows = new ArrayList<>();
        for (var item : items.values()) {
            ReorderRow row = row(item, stocks.get(item.id()), sold.getOrDefault(item.id(), BigDecimal.ZERO),
                    onOrder.getOrDefault(item.id(), BigDecimal.ZERO), wanted.get(item.id()),
                    suppliers.get(item.id()), days, lead, cover);
            if (row != null) {
                rows.add(row);
            }
        }
        rows.sort(Comparator.comparing((ReorderRow r) -> r.shortBookId() == null)
                .thenComparing(r -> new BigDecimal(r.onHand()).signum() > 0)
                .thenComparing(ReorderRow::itemName, String.CASE_INSENSITIVE_ORDER));
        return new ReorderSuggestions(branches, branchId, days, lead, cover, permissions.has(MANAGE), rows);
    }

    private static ReorderRow row(ReorderQueries.ItemFacts item, ItemStock s, BigDecimal soldQty, BigDecimal onOrder,
            ReorderQueries.Entry entry, ReorderQueries.SupplierRate supplier, int days, int lead, int cover) {
        BigDecimal onHand = s == null ? BigDecimal.ZERO : s.onHand();
        BigDecimal min = s == null ? null : s.minQty();
        BigDecimal safety = min == null ? BigDecimal.ZERO : min;
        BigDecimal leadDays = BigDecimal.valueOf(lead);
        BigDecimal window = BigDecimal.valueOf(days);
        // The point and the average first; the target needs them.
        var basis = Reorder.compute(soldQty, window, leadDays, safety, BigDecimal.ZERO, onHand, onOrder,
                BigDecimal.ZERO);
        BigDecimal computedMin = basis.avgDailySale().multiply(leadDays).setScale(0, RoundingMode.CEILING);
        BigDecimal computedMax = basis.avgDailySale().multiply(BigDecimal.valueOf((long) lead + cover))
                .setScale(0, RoundingMode.CEILING);
        BigDecimal target;
        if (s != null && s.maxQty() != null) {
            target = s.maxQty();
        } else if (s != null && s.reorderQty() != null) {
            target = basis.reorderPoint().add(s.reorderQty());
        } else {
            target = computedMax.add(safety);
        }
        BigDecimal suggested = Reorder.compute(soldQty, window, leadDays, safety, target, onHand, onOrder,
                BigDecimal.ZERO).suggestedQty();
        BigDecimal position = onHand.add(onOrder);
        boolean hasBasis = min != null || soldQty.signum() > 0;
        boolean low = hasBasis && position.compareTo(basis.reorderPoint()) <= 0 && suggested.signum() > 0;
        List<String> reasons = new ArrayList<>();
        if (entry != null) {
            reasons.add("SHORT_BOOK");
            if (entry.qty() != null && entry.qty().compareTo(suggested) > 0) {
                suggested = entry.qty();
            }
        }
        if (low) {
            reasons.add(min != null && onHand.compareTo(min) <= 0 ? "BELOW_MINIMUM" : "BELOW_REORDER_POINT");
        }
        if (reasons.isEmpty()) {
            return null;
        }
        boolean sells = soldQty.signum() > 0;
        return new ReorderRow(item.id(), item.code(), item.name(), qty(onHand), qty(onOrder), qty(min),
                qty(s == null ? null : s.maxQty()), qty(soldQty), basis.avgDailySale().toPlainString(),
                qty(basis.reorderPoint()), sells ? qty(computedMin) : null, sells ? qty(computedMax) : null,
                qty(suggested), supplier == null ? null : supplier.supplierId(),
                supplier == null ? null : supplier.supplierName(),
                supplier == null || supplier.rate() == null ? null
                        : supplier.rate().setScale(4, RoundingMode.HALF_UP).toPlainString(),
                entry == null ? null : entry.id(), entry == null ? 0 : entry.version(), reasons);
    }

    // ------------------------------------------------------------------ short book

    @Transactional(readOnly = true)
    public ShortBook shortBook(UUID wantedBranch, String status) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        UUID branchId = requireBranch(tenantId, wantedBranch);
        String wanted = status == null || status.isBlank() ? "OPEN" : status.trim();
        if (!List.of("OPEN", "ORDERED", "CLOSED").contains(wanted)) {
            throw bad("PURCHASE_SHORTBOOK_STATUS_INVALID", "Choose open, ordered or closed.");
        }
        return new ShortBook(queries.entries(tenantId, branchId, wanted).stream().map(ReorderService::view).toList());
    }

    @Transactional
    public ShortBookEntry add(UUID wantedBranch, UUID itemId, String qtyText, String noteText) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID branchId = requireBranch(tenantId, wantedBranch);
        if (itemId == null || queries.orderable(tenantId, List.of(itemId)).isEmpty()) {
            throw bad("PURCHASE_SHORTBOOK_ITEM_UNKNOWN", "Choose an active medicine.");
        }
        BigDecimal qty = null;
        String raw = qtyText == null ? "" : qtyText.trim();
        if (!raw.isEmpty()) {
            if (!QTY.matcher(raw).matches() || new BigDecimal(raw).signum() == 0) {
                throw bad("PURCHASE_SHORTBOOK_QTY_INVALID", "Enter a quantity above 0, with up to 3 decimals.");
            }
            qty = new BigDecimal(raw);
        }
        String note = noteText == null ? "" : noteText.trim();
        if (note.length() > 200 || CONTROL.matcher(note).find()) {
            throw bad("PURCHASE_SHORTBOOK_NOTE_INVALID", "Keep the note under 200 characters.");
        }
        UUID id = Uuids.v7();
        if (!queries.insert(tenantId, id, branchId, itemId, qty, note.isEmpty() ? null : note,
                TenantContext.userId().orElse(null), clock.instant())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PURCHASE_SHORTBOOK_EXISTS",
                    "This medicine is already in the short book for this branch.");
        }
        ShortBookEntry entry = view(require(tenantId, id));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.SHORT_BOOK, id,
                "Added " + entry.itemName() + " to the short book"));
        return entry;
    }

    /** {@code ORDERED} (with the purchase order made for it) or {@code CLOSED} (no longer wanted). */
    @Transactional
    public ShortBookEntry close(UUID id, String outcome, UUID purchaseOrderId, long version) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        var entry = require(tenantId, id);
        requireBranch(tenantId, entry.branchId());
        if (!"ORDERED".equals(outcome) && !"CLOSED".equals(outcome)) {
            throw bad("PURCHASE_SHORTBOOK_STATUS_INVALID", "Choose ordered or closed.");
        }
        UUID order = "ORDERED".equals(outcome) ? purchaseOrderId : null;
        if (order != null && !queries.orderExists(tenantId, order, entry.branchId())) {
            throw bad("PURCHASE_SHORTBOOK_ORDER_UNKNOWN", "That purchase order isn't one of this branch's.");
        }
        if (!queries.close(tenantId, id, outcome, order, version, TenantContext.userId().orElse(null),
                clock.instant())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        ShortBookEntry after = view(require(tenantId, id));
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SHORT_BOOK, id,
                ("ORDERED".equals(outcome) ? "Ordered " : "Closed ") + after.itemName() + " from the short book"));
        return after;
    }

    private ReorderQueries.Entry require(UUID tenantId, UUID id) {
        return queries.entry(tenantId, id).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "PURCHASE_SHORTBOOK_NOT_FOUND", "This short book entry doesn't exist."));
    }

    private UUID requireBranch(UUID tenantId, UUID wanted) {
        List<ReorderBranch> branches = orders.usableBranches(tenantId).stream()
                .map(b -> new ReorderBranch(b.id(), b.name())).toList();
        UUID branchId = branch(branches, wanted);
        if (branchId == null) {
            throw bad("PURCHASE_ORDER_BRANCH_INVALID", "Choose one of the branches you work at.");
        }
        return branchId;
    }

    /** The branch asked for when the person works there; with none asked, their first. */
    private static UUID branch(List<ReorderBranch> usable, UUID wanted) {
        if (wanted == null) {
            return usable.isEmpty() ? null : usable.get(0).id();
        }
        return usable.stream().map(ReorderBranch::id).filter(wanted::equals).findFirst()
                .orElseThrow(() -> bad("PURCHASE_ORDER_BRANCH_INVALID", "Choose one of the branches you work at."));
    }

    private static ShortBookEntry view(ReorderQueries.Entry e) {
        return new ShortBookEntry(e.id(), e.itemId(), e.itemCode(), e.itemName(), qty(e.qty()), e.note(), e.status(),
                e.purchaseOrderId(), e.createdAt(), e.version());
    }

    private static String qty(BigDecimal v) {
        return v == null ? null : v.stripTrailingZeros().toPlainString();
    }

    private static MarunthagamException bad(String code, String message) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, code, message);
    }
}
