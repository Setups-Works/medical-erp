package com.setupsworks.marunthagam.modules.purchase.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.export.ReportExporter;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.inventory.api.ReorderFacts.ItemStock;
import com.setupsworks.marunthagam.modules.inventory.api.ReorderFacts;
import com.setupsworks.marunthagam.modules.inventory.api.UnitsSold;
import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseItem;
import com.setupsworks.marunthagam.modules.purchase.domain.ReorderFigures;
import com.setupsworks.marunthagam.modules.purchase.domain.ShortBookEntry;
import com.setupsworks.marunthagam.modules.purchase.domain.ShortBookStatus;
import com.setupsworks.marunthagam.modules.purchase.dto.request.ShortBookCloseRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.request.ShortBookRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.response.ReorderBranchResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.ReorderRowResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.ReorderSuggestionsResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.ShortBookEntryResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.ShortBookResponse;
import com.setupsworks.marunthagam.modules.purchase.mapper.ReorderMapper;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseItemRepository;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseOrderLineRepository.ItemQty;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseOrderLineRepository;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseOrderRepository;
import com.setupsworks.marunthagam.modules.purchase.repository.ShortBookEntryRepository;
import com.setupsworks.marunthagam.modules.purchase.repository.SupplierItemRateRepository.ItemSource;
import com.setupsworks.marunthagam.modules.purchase.repository.SupplierItemRateRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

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

    private static final String VIEW = "purchase.reorder.view";
    private static final String MANAGE = "purchase.reorder.manage";
    private static final int SHORT_BOOK_MAX = 500;
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Kolkata");
    private static final Pattern QTY = Pattern.compile("^\\d{1,10}(\\.\\d{1,3})?$");
    private static final Pattern CONTROL = Pattern.compile("\\p{Cntrl}");

    private final PurchaseItemRepository items;
    private final PurchaseOrderRepository orderRows;
    private final PurchaseOrderLineRepository orderLines;
    private final SupplierItemRateRepository rates;
    private final ShortBookEntryRepository entries;
    private final ShortBookWriter writer;
    private final ReorderMapper mapper;
    private final ReorderFacts stock;
    private final UnitsSold sales;
    private final PurchaseOrderService orders;
    private final SettingsFacade settings;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;
    private final ReportExporter exporter;
    private final TransactionTemplate reading;

    ReorderService(PurchaseItemRepository items, PurchaseOrderRepository orderRows,
            PurchaseOrderLineRepository orderLines, SupplierItemRateRepository rates, ShortBookEntryRepository entries,
            ShortBookWriter writer, ReorderMapper mapper, ReorderFacts stock, UnitsSold sales,
            PurchaseOrderService orders, SettingsFacade settings, PermissionChecker permissions, AuditRecorder audit,
            Clock clock, ReportExporter exporter, PlatformTransactionManager transactions) {
        this.items = items;
        this.orderRows = orderRows;
        this.orderLines = orderLines;
        this.rates = rates;
        this.entries = entries;
        this.writer = writer;
        this.mapper = mapper;
        this.stock = stock;
        this.sales = sales;
        this.orders = orders;
        this.settings = settings;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
        this.exporter = exporter;
        this.reading = new TransactionTemplate(transactions);
        this.reading.setReadOnly(true);
    }

    /** The suggestions of one branch as a file (the reorder report); the same figures and permission as the screen. */
    public long export(UUID wantedBranch, ReportExporter.Sink sink) {
        // Read in a transaction of its own: the file is then written without a database connection held.
        List<ReorderRowResponse> rows = reading.execute(s -> suggestions(wantedBranch)).rows();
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
                Map.of()), sink);
    }

    @Transactional(readOnly = true)
    public ReorderSuggestionsResponse suggestions(UUID wantedBranch) {
        UUID tenantId = TenantContext.requireTenantId();
        var usable = orders.usableBranches(tenantId);
        List<ReorderBranchResponse> branches = usable.stream().map(mapper::toBranch).toList();
        int days = settings.number("reorder.velocity_days");
        int lead = settings.number("reorder.lead_time_days");
        int cover = settings.number("reorder.cover_days");
        UUID branchId = branch(branches, wantedBranch);
        if (branchId == null) {
            return new ReorderSuggestionsResponse(branches, null, days, lead, cover, permissions.has(MANAGE), List.of());
        }
        LocalDate today = LocalDate.now(clock.withZone(BUSINESS_ZONE));
        Map<UUID, ItemStock> stocks = stock.stockAndLevels(tenantId, branchId, today);
        Map<UUID, BigDecimal> sold = sales.unitsSold(tenantId, branchId, today.minusDays(days - 1L), today);
        Map<UUID, ShortBookEntry> wanted = entries.findNewest(tenantId, branchId, ShortBookStatus.OPEN,
                Limit.of(SHORT_BOOK_MAX)).stream().collect(Collectors.toMap(e -> e.getItem().getId(), e -> e));
        Map<UUID, BigDecimal> onOrder = orderLines.sumOnOrder(tenantId, branchId).stream()
                .collect(Collectors.toMap(ItemQty::getItemId, ItemQty::getQty));
        Set<UUID> ids = new HashSet<>(stocks.keySet());
        ids.addAll(sold.keySet());
        ids.addAll(wanted.keySet());
        List<PurchaseItem> orderable = ids.isEmpty() ? List.of() : items.findOrderable(tenantId, ids);
        Map<UUID, ItemSource> suppliers = orderable.isEmpty() ? Map.of()
                : rates.findSources(tenantId, orderable.stream().map(PurchaseItem::getId).toList()).stream()
                        .collect(Collectors.toMap(ItemSource::getItemId, s -> s));
        List<ReorderRowResponse> rows = new ArrayList<>();
        for (PurchaseItem item : orderable) {
            UUID id = item.getId();
            ShortBookEntry entry = wanted.get(id);
            ReorderFigures figures = ReorderFigures.of(stocks.get(id), sold.getOrDefault(id, BigDecimal.ZERO),
                    onOrder.getOrDefault(id, BigDecimal.ZERO), entry != null, entry == null ? null : entry.getQty(),
                    new ReorderFigures.Days(days, lead, cover));
            if (figures.worthShowing()) {
                rows.add(mapper.toRow(item, figures, suppliers.get(id), entry, entry == null ? 0 : entry.getVersion()));
            }
        }
        rows.sort(Comparator.comparing((ReorderRowResponse r) -> r.shortBookId() == null)
                .thenComparing(r -> new BigDecimal(r.onHand()).signum() > 0)
                .thenComparing(ReorderRowResponse::itemName, String.CASE_INSENSITIVE_ORDER));
        return new ReorderSuggestionsResponse(branches, branchId, days, lead, cover, permissions.has(MANAGE), rows);
    }

    // ------------------------------------------------------------------ short book

    @Transactional(readOnly = true)
    public ShortBookResponse shortBook(UUID wantedBranch, String status) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID branchId = requireBranch(tenantId, wantedBranch);
        String wanted = status == null || status.isBlank() ? "OPEN" : status.trim();
        if (!List.of("OPEN", "ORDERED", "CLOSED").contains(wanted)) {
            throw bad("PURCHASE_SHORTBOOK_STATUS_INVALID", "Choose open, ordered or closed.");
        }
        return new ShortBookResponse(entries.findNewest(tenantId, branchId, ShortBookStatus.valueOf(wanted),
                Limit.of(SHORT_BOOK_MAX)).stream().map(mapper::toEntry).toList());
    }

    @Transactional
    public ShortBookEntryResponse add(ShortBookRequest r) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID branchId = requireBranch(tenantId, r.branchId());
        PurchaseItem item = items.findOrderable(tenantId, List.of(r.itemId())).stream().findFirst()
                .orElseThrow(() -> bad("PURCHASE_SHORTBOOK_ITEM_UNKNOWN", "Choose an active medicine."));
        BigDecimal qty = null;
        String raw = r.qty() == null ? "" : r.qty().trim();
        if (!raw.isEmpty()) {
            if (!QTY.matcher(raw).matches() || new BigDecimal(raw).signum() == 0) {
                throw bad("PURCHASE_SHORTBOOK_QTY_INVALID", "Enter a quantity above 0, with up to 3 decimals.");
            }
            qty = new BigDecimal(raw);
        }
        String note = r.note() == null ? "" : r.note().trim();
        if (note.length() > 200 || CONTROL.matcher(note).find()) {
            throw bad("PURCHASE_SHORTBOOK_NOTE_INVALID", "Keep the note under 200 characters.");
        }
        ShortBookEntryResponse entry = mapper.toEntry(writer.add(tenantId, branchId, item, qty,
                note.isEmpty() ? null : note, TenantContext.userId().orElse(null))
                .orElseThrow(() -> PurchaseErrors.conflict("PURCHASE_SHORTBOOK_EXISTS",
                        "This medicine is already in the short book for this branch.")));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.SHORT_BOOK, entry.id(),
                "Added " + entry.itemName() + " to the short book"));
        return entry;
    }

    /** {@code ORDERED} (with the purchase order made for it) or {@code CLOSED} (no longer wanted). */
    @Transactional
    public ShortBookEntryResponse close(UUID id, ShortBookCloseRequest r, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        ShortBookEntry entry = entries.findForUpdate(tenantId, id).orElseThrow(() -> PurchaseErrors.notFound(
                "PURCHASE_SHORTBOOK_NOT_FOUND", "This short book entry doesn't exist."));
        requireBranch(tenantId, entry.getBranchId());
        boolean ordered = "ORDERED".equals(r.outcome());
        if (!ordered && !"CLOSED".equals(r.outcome())) {
            throw bad("PURCHASE_SHORTBOOK_STATUS_INVALID", "Choose ordered or closed.");
        }
        if (ordered && r.purchaseOrderId() != null && !orderRows.existsByTenantIdAndIdAndBranchId(tenantId,
                r.purchaseOrderId(), entry.getBranchId())) {
            throw bad("PURCHASE_SHORTBOOK_ORDER_UNKNOWN", "That purchase order isn't one of this branch's.");
        }
        if (entry.getStatus() != ShortBookStatus.OPEN || entry.getVersion() != version) {
            throw PurchaseErrors.changedMeanwhile();
        }
        if (ordered) {
            entry.ordered(r.purchaseOrderId(), userId, clock.instant());
        } else {
            entry.close(userId, clock.instant());
        }
        ShortBookEntryResponse after = mapper.toEntry(entries.saveAndFlush(entry));
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SHORT_BOOK, id,
                (ordered ? "Ordered " : "Closed ") + after.itemName() + " from the short book"));
        return after;
    }

    private UUID requireBranch(UUID tenantId, UUID wanted) {
        List<ReorderBranchResponse> branches = orders.usableBranches(tenantId).stream()
                .map(mapper::toBranch).toList();
        UUID branchId = branch(branches, wanted);
        if (branchId == null) {
            throw bad("PURCHASE_ORDER_BRANCH_INVALID", "Choose one of the branches you work at.");
        }
        return branchId;
    }

    /** The branch asked for when the person works there; with none asked, their first. */
    private static UUID branch(List<ReorderBranchResponse> usable, UUID wanted) {
        if (wanted == null) {
            return usable.isEmpty() ? null : usable.get(0).id();
        }
        return usable.stream().map(ReorderBranchResponse::id).filter(wanted::equals).findFirst()
                .orElseThrow(() -> bad("PURCHASE_ORDER_BRANCH_INVALID", "Choose one of the branches you work at."));
    }

    private static MarunthagamException bad(String code, String message) {
        return new MarunthagamException(ErrorKind.INVALID, code, message);
    }
}
