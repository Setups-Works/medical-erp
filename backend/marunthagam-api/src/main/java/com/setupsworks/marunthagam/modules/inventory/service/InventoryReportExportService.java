package com.setupsworks.marunthagam.modules.inventory.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.export.ReportExporter.Export;
import com.setupsworks.marunthagam.common.export.ReportExporter.Sink;
import com.setupsworks.marunthagam.common.export.ReportExporter;
import com.setupsworks.marunthagam.modules.inventory.domain.BatchStatus;
import com.setupsworks.marunthagam.modules.inventory.domain.ExpiryWindow;
import com.setupsworks.marunthagam.modules.inventory.domain.LowStockState;
import com.setupsworks.marunthagam.modules.inventory.domain.ReorderRules;
import com.setupsworks.marunthagam.modules.inventory.domain.StockRules;
import com.setupsworks.marunthagam.modules.inventory.domain.ValuationRules;
import com.setupsworks.marunthagam.modules.inventory.dto.request.BatchStatusFilter;
import com.setupsworks.marunthagam.modules.inventory.dto.request.LowStockView;
import com.setupsworks.marunthagam.modules.inventory.dto.request.StockView;
import com.setupsworks.marunthagam.modules.inventory.dto.request.ValuationGroup;
import com.setupsworks.marunthagam.modules.inventory.mapper.ExpiryMapper;
import com.setupsworks.marunthagam.modules.inventory.repository.ExpiryQueries.Range;
import com.setupsworks.marunthagam.modules.inventory.repository.ExpiryQueries;
import com.setupsworks.marunthagam.modules.inventory.repository.ReorderLevelQueries;
import com.setupsworks.marunthagam.modules.inventory.repository.StockQueries;
import com.setupsworks.marunthagam.modules.inventory.repository.ValuationQueries;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;

/**
 * CSV downloads of the inventory reports (RPT-04 stock, RPT-05 expiry, INV-06 low stock, INV-10 valuation, all RPT-16):
 * the same filters, validation, rows and columns as the list endpoints, every row of the filter instead of one page,
 * written by the shared {@link ReportExporter} (row cap, audit entry, streamed). Contract decision of
 * docs/api/INVENTORY_DASHBOARD_AND_REPORTS.md: the download needs the SAME permission as the screen (builder's
 * choice, Prakalya to confirm), so there is no separate export permission here. A cell for something unknown (a cost,
 * a supplier) is empty; quantities and money are the exact 4 dp text the API sends.
 */
@Service
public class InventoryReportExportService {

    // What the audit entry of each file names as the permission it was taken with.
    private static final String STOCK_VIEW = "inventory.stock.view";
    private static final String LOW_STOCK_VIEW = "inventory.lowstock.view";
    private static final String VALUATION_VIEW = "inventory.valuation.view";

    private final StockQueries stock;
    private final ExpiryQueries expiry;
    private final ReorderLevelQueries reorder;
    private final ValuationQueries valuation;
    private final ExpiryService expiryService;
    private final ExpiryMapper suppliers;
    private final InventoryProperties properties;
    private final ReportExporter exporter;
    private final Clock clock;
    private final SettingsFacade settings;

    InventoryReportExportService(StockQueries stock, ExpiryQueries expiry, ReorderLevelQueries reorder, ValuationQueries valuation,
            ExpiryService expiryService, ExpiryMapper suppliers, InventoryProperties properties, ReportExporter exporter,
            Clock clock,
            SettingsFacade settings) {
        this.stock = stock;
        this.expiry = expiry;
        this.reorder = reorder;
        this.valuation = valuation;
        this.expiryService = expiryService;
        this.suppliers = suppliers;
        this.properties = properties;
        this.exporter = exporter;
        this.clock = clock;
        this.settings = settings;
    }

    public long stock(String q, UUID branchId, StockView view, Sink sink) {
        UUID tenantId = TenantContext.requireTenantId();
        String search = StockService.search(q);
        checkBranch(tenantId, branchId);
        LocalDate today = StockRules.today(clock);
        LocalDate near = StockRules.nearExpiryLimit(today, properties.nearExpiryDays());
        return exporter.export(new Export(STOCK_VIEW, "stock", "the stock report",
                List.of("Medicine code", "Medicine", "On hand", "Batches", "Stock value", "Earliest expiry",
                        "Has expired batch", "Has near-expiry batch"),
                () -> stock.totals(tenantId, branchId, search, view, today, near).itemCount(),
                (offset, limit) -> stock.page(tenantId, branchId, search, view, today, near, offset, limit).stream()
                        .map(r -> cells(r.itemCode(), r.itemName(), StockRules.text(r.onHand()),
                                String.valueOf(r.batchCount()), StockRules.text(r.stockValue()),
                                text(r.earliestExpiry()), String.valueOf(r.expiredBatches() > 0),
                                String.valueOf(r.nearExpiryBatches() > 0)))
                        .toList(),
                filters(search, branchId, "view", view)), sink);
    }

    public long batches(String q, UUID branchId, StockView view, BatchStatusFilter filter, Sink sink) {
        BatchStatus status = filter == null ? null : BatchStatus.valueOf(filter.name());
        UUID tenantId = TenantContext.requireTenantId();
        String search = StockService.search(q);
        checkBranch(tenantId, branchId);
        LocalDate today = StockRules.today(clock);
        LocalDate near = StockRules.nearExpiryLimit(today, properties.nearExpiryDays());
        Map<String, Object> shown = filters(search, branchId, "view", view);
        put(shown, "status", status);
        return exporter.export(new Export(STOCK_VIEW, "stock-batches", "the batch-wise stock report",
                List.of("Medicine code", "Medicine", "Branch", "Batch", "Manufacture date", "Expiry date", "MRP", "PTR",
                        "Purchase rate", "Landed cost", "Quantity", "Value", "Status", "Days to expiry",
                        "Expiry state"),
                () -> stock.batchTotals(tenantId, branchId, search, view, status, today, near).batchCount(),
                (offset, limit) -> stock.batchPage(tenantId, branchId, search, view, status, today, near, offset, limit)
                        .stream().map(b -> {
                            BigDecimal value = StockRules.batchValue(b.qty(),
                                    StockRules.unitCost(b.landedCost(), b.purchaseRate()));
                            return cells(b.itemCode(), b.itemName(), b.branchName(), b.batchNo(), text(b.mfgDate()),
                                    text(b.expiryDate()), StockRules.text(b.mrp()), optional(b.ptr()),
                                    optional(b.purchaseRate()), optional(b.landedCost()), StockRules.text(b.qty()),
                                    optional(value), b.status(),
                                    String.valueOf(StockRules.daysToExpiry(b.expiryDate(), today)),
                                    StockRules.expiryState(b.expiryDate(), today, properties.nearExpiryDays())
                                            .name());
                        }).toList(),
                shown), sink);
    }

    public long expiry(String windowText, UUID branchId, String q, Sink sink) {
        UUID tenantId = TenantContext.requireTenantId();
        ExpiryWindow window = expiryService.window(windowText);
        String search = StockService.search(q);
        expiryService.checkBranch(tenantId, branchId);
        Range range = expiryService.range(window);
        LocalDate today = range.today();
        Map<String, Object> shown = filters(search, branchId, "window", window.key());
        return exporter.export(new Export(STOCK_VIEW, "stock-expiry-" + window.key().toLowerCase(java.util.Locale.ROOT),
                "the expiry report (" + window.key() + ")",
                List.of("Medicine code", "Medicine", "Branch", "Batch", "Expiry date", "Days to expiry", "Quantity",
                        "MRP", "Landed cost", "Value", "Status"),
                () -> expiry.count(tenantId, range, branchId, search),
                (offset, limit) -> expiry.page(tenantId, range, branchId, search, offset, limit).stream()
                        .map(r -> expiryService.batch(r, today))
                        .map(b -> cells(b.itemCode(), b.itemName(), b.branchName(), b.batchNo(),
                                text(b.expiryDate()), String.valueOf(b.daysToExpiry()), b.qty(), b.mrp(),
                                b.landedCost(), b.value(), b.status()))
                        .toList(),
                shown), sink);
    }

    /** Near-expiry stock by supplier, for returns (RPT-05). An empty Supplier cell is stock with no single supplier. */
    public long expirySuppliers(String windowText, UUID branchId, Sink sink) {
        UUID tenantId = TenantContext.requireTenantId();
        ExpiryWindow window = expiryService.window(windowText);
        expiryService.checkBranch(tenantId, branchId);
        Range range = expiryService.range(window);
        return exporter.export(new Export(STOCK_VIEW,
                "stock-expiry-suppliers-" + window.key().toLowerCase(java.util.Locale.ROOT),
                "the expiry report by supplier (" + window.key() + ")",
                List.of("Supplier", "Batches", "Quantity", "Value"),
                () -> expiry.supplierCount(tenantId, range, branchId),
                (offset, limit) -> expiry.suppliers(tenantId, range, branchId, offset, limit).stream()
                        .map(suppliers::toSupplier)
                        .map(l -> cells(l.supplierName(), l.batches(), l.quantity(), l.value()))
                        .toList(),
                filters(null, branchId, "window", window.key())), sink);
    }

    public long lowStock(String q, UUID branchId, LowStockView view, Sink sink) {
        UUID tenantId = TenantContext.requireTenantId();
        String search = StockService.search(q);
        checkBranch(tenantId, branchId);
        return exporter.export(new Export(LOW_STOCK_VIEW, "low-stock", "the low stock report",
                List.of("Medicine code", "Medicine", "Branch", "On hand", "Minimum", "Maximum", "Reorder quantity",
                        "Suggested order quantity", "State"),
                () -> reorder.countRows(tenantId, branchId, search, view),
                (offset, limit) -> reorder.rows(tenantId, branchId, search, view, offset, limit).stream().map(r -> {
                    LowStockState state = ReorderRules.state(r.onHand(), r.minQty());
                    BigDecimal suggested = ReorderRules.suggestedOrderQty(state, r.onHand(), r.maxQty(),
                            r.reorderQty());
                    return cells(r.itemCode(), r.itemName(), r.branchName(), StockRules.text(r.onHand()),
                            StockRules.text(r.minQty()), optional(r.maxQty()), optional(r.reorderQty()),
                            optional(suggested), state.name());
                }).toList(),
                filters(search, branchId, "view", view)), sink);
    }

    public long valuation(LocalDate asOn, UUID branchId, ValuationGroup groupBy, String q, Sink sink) {
        UUID tenantId = TenantContext.requireTenantId();
        LocalDate today = StockRules.today(clock);
        LocalDate date = asOn == null ? today : asOn;
        if (ValuationRules.inTheFuture(date, today)) {
            throw new MarunthagamException(ErrorKind.INVALID, "INVENTORY_AS_ON_DATE_INVALID",
                    "Pick today or an earlier date: stock can't be valued in the future.");
        }
        String search = StockService.search(q);
        checkBranch(tenantId, branchId);
        ValuationGroup by = groupBy == null ? ValuationGroup.BRANCH : groupBy;
        java.time.Instant cutoff = ValuationRules.cutoff(date);
        Map<String, Object> shown = filters(search, branchId, "groupBy", by);
        shown.put("asOn", date);
        shown.put("method", settings.option(ValuationRules.METHOD_SETTING));
        return exporter.export(new Export(VALUATION_VIEW, "stock-valuation", "the stock valuation report",
                List.of(by == ValuationGroup.BRANCH ? "Branch" : "Medicine", "Quantity", "Value", "Batches",
                        "Batches without a cost"),
                () -> valuation.totals(tenantId, cutoff, branchId, search, by).groupCount(),
                (offset, limit) -> valuation.groups(tenantId, cutoff, branchId, search, by, offset, limit).stream()
                        .map(g -> cells(g.label(), StockRules.text(g.qty()), StockRules.text(g.value()),
                                String.valueOf(g.batchCount()), String.valueOf(g.missingCostBatches())))
                        .toList(),
                shown), sink);
    }

    private void checkBranch(UUID tenantId, UUID branchId) {
        if (branchId != null && !stock.branchExists(tenantId, branchId)) {
            throw new MarunthagamException(ErrorKind.NOT_FOUND, "INVENTORY_BRANCH_NOT_FOUND", "This branch doesn't exist.");
        }
    }

    private static String optional(BigDecimal v) {
        return v == null ? null : StockRules.text(v);
    }

    private static String text(LocalDate d) {
        return d == null ? null : d.toString();
    }

    private static List<String> cells(String... values) {
        return new ArrayList<>(java.util.Arrays.asList(values));
    }

    private static Map<String, Object> filters(String search, UUID branchId, String key, Object value) {
        Map<String, Object> m = new LinkedHashMap<>();
        put(m, "search", search);
        put(m, "branchId", branchId);
        put(m, key, value);
        return m;
    }

    private static void put(Map<String, Object> m, String key, Object value) {
        if (value != null) {
            m.put(key, value);
        }
    }
}
