package com.setupsworks.marunthagam.modules.reporting.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.export.ReportExporter;
import com.setupsworks.marunthagam.common.export.ReportExporter.Export;
import com.setupsworks.marunthagam.common.export.ReportExporter.Sink;
import com.setupsworks.marunthagam.modules.sales.api.SalesBatchHistory;
import com.setupsworks.marunthagam.modules.sales.api.SalesBatchHistory.BatchFilter;
import com.setupsworks.marunthagam.modules.sales.api.SalesDiscountHistory;
import com.setupsworks.marunthagam.modules.sales.api.SalesDiscountHistory.DiscountFilter;
import com.setupsworks.marunthagam.modules.sales.api.SalesHistory;
import com.setupsworks.marunthagam.modules.sales.api.SalesHistory.ItemFilter;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;

/**
 * CSV downloads of the sales-side reports (RPT-02 item-wise sales, RPT-15 discounts, RPT-14 batch traceability, all
 * RPT-16). Same filters, validation and rows as the screens ({@link SalesReportService}, {@link DiscountReportService},
 * {@link BatchSalesReportService}), no paging; the file is written by the shared {@link ReportExporter}. Each report has
 * its own export permission (builder's choice: held by the same roles that can view it; Prakalya to confirm), so the
 * right to look at a report and the right to take its data away can be split later without code changes.
 */
@Service
public class SalesReportExportService {

    public static final String SALES_EXPORT = "reporting.sales.export";
    public static final String DISCOUNT_EXPORT = "reporting.discount.export";
    public static final String BATCH_EXPORT = "reporting.batch.export";

    private final SalesHistory sales;
    private final SalesDiscountHistory discounts;
    private final SalesBatchHistory batches;
    private final ReportExporter exporter;
    private final PermissionChecker permissions;

    SalesReportExportService(SalesHistory sales, SalesDiscountHistory discounts, SalesBatchHistory batches,
            ReportExporter exporter, PermissionChecker permissions) {
        this.sales = sales;
        this.discounts = discounts;
        this.batches = batches;
        this.exporter = exporter;
        this.permissions = permissions;
    }

    public long salesItems(UUID branchId, LocalDate from, LocalDate to, String q, Sink sink) {
        permissions.require(SALES_EXPORT);
        UUID tenantId = TenantContext.requireTenantId();
        ItemFilter filter = SalesReportService.filter(branchId, from, to, q);
        return exporter.export(new Export(SALES_EXPORT, "sales-items", "the item-wise sales report",
                List.of("Medicine code", "Medicine", "Quantity", "Free quantity", "Invoices", "Taxable", "Total"),
                () -> sales.itemSalesCount(tenantId, filter),
                (offset, limit) -> sales.itemSales(tenantId, filter, offset, limit).stream()
                        .map(r -> cells(r.itemCode(), r.itemName(), r.qty().toPlainString(),
                                r.freeQty().toPlainString(), String.valueOf(r.invoiceCount()),
                                SalesReportService.money(r.taxable()), SalesReportService.money(r.total())))
                        .toList(),
                filters(branchId, from, to, filter.q())), sink);
    }

    public long discountItems(UUID branchId, LocalDate from, LocalDate to, String q, Sink sink) {
        permissions.require(DISCOUNT_EXPORT);
        UUID tenantId = TenantContext.requireTenantId();
        DiscountFilter filter = DiscountReportService.filter(branchId, from, to, q);
        return exporter.export(new Export(DISCOUNT_EXPORT, "discount-items", "the discount report by medicine",
                List.of("Medicine code", "Medicine", "Lines", "Invoices", "Gross", "Discount", "Discount %"),
                () -> discounts.byItemCount(tenantId, filter),
                (offset, limit) -> discounts.byItem(tenantId, filter, offset, limit).stream()
                        .map(r -> cells(r.itemCode(), r.itemName(), String.valueOf(r.lineCount()),
                                String.valueOf(r.invoiceCount()), DiscountReportService.money(r.gross()),
                                DiscountReportService.money(r.discount()),
                                DiscountReportService.pct(r.discount(), r.gross())))
                        .toList(),
                filters(branchId, from, to, filter.q())), sink);
    }

    public long discountUsers(UUID branchId, LocalDate from, LocalDate to, String q, Sink sink) {
        permissions.require(DISCOUNT_EXPORT);
        UUID tenantId = TenantContext.requireTenantId();
        DiscountFilter filter = DiscountReportService.filter(branchId, from, to, q);
        return exporter.export(new Export(DISCOUNT_EXPORT, "discount-users", "the discount report by user",
                List.of("User", "Invoices", "Gross", "Discount", "Discount %"),
                () -> discounts.byUserCount(tenantId, filter),
                (offset, limit) -> discounts.byUser(tenantId, filter, offset, limit).stream()
                        .map(r -> cells(r.userName(), String.valueOf(r.invoiceCount()),
                                DiscountReportService.money(r.gross()), DiscountReportService.money(r.discount()),
                                DiscountReportService.pct(r.discount(), r.gross())))
                        .toList(),
                filters(branchId, from, to, filter.q())), sink);
    }

    public long batches(UUID branchId, LocalDate from, LocalDate to, String q, Sink sink) {
        permissions.require(BATCH_EXPORT);
        UUID tenantId = TenantContext.requireTenantId();
        BatchSalesReportService.checkRange(from, to);
        BatchFilter filter = new BatchFilter(branchId, from, to, BatchSalesReportService.search(q));
        return exporter.export(new Export(BATCH_EXPORT, "sales-batches", "the batch-wise sales report",
                List.of("Medicine code", "Medicine", "Batch", "Expiry date", "Quantity", "Free quantity", "Invoices",
                        "Last sold on"),
                () -> batches.batchesCount(tenantId, filter),
                (offset, limit) -> batches.batches(tenantId, filter, offset, limit).stream()
                        .map(r -> cells(r.itemCode(), r.itemName(), r.batchNo(), String.valueOf(r.expiryDate()),
                                BatchSalesReportService.qty(r.qty()), BatchSalesReportService.qty(r.freeQty()),
                                String.valueOf(r.invoiceCount()),
                                r.lastSoldOn() == null ? null : r.lastSoldOn().toString()))
                        .toList(),
                filters(branchId, from, to, filter.q())), sink);
    }

    /** Who received one batch of one medicine: the recall list. */
    public long batchRecipients(UUID itemId, String batchNo, UUID branchId, LocalDate from, LocalDate to, Sink sink) {
        permissions.require(BATCH_EXPORT);
        UUID tenantId = TenantContext.requireTenantId();
        BatchSalesReportService.checkRange(from, to);
        String batch = BatchSalesReportService.batchNo(batchNo);
        BatchFilter filter = new BatchFilter(branchId, from, to, null);
        Map<String, Object> shown = filters(branchId, from, to, null);
        shown.put("itemId", itemId);
        shown.put("batchNo", batch);
        return exporter.export(new Export(BATCH_EXPORT, "batch-recipients", "who received a batch",
                List.of("Invoice no", "Invoice date", "Branch", "Customer", "Customer GSTIN", "Quantity",
                        "Free quantity"),
                () -> batches.recipientsCount(tenantId, itemId, batch, filter),
                (offset, limit) -> batches.recipients(tenantId, itemId, batch, filter, offset, limit).stream()
                        .map(r -> cells(r.docNo(), String.valueOf(r.docDate()), r.branchName(), r.customerName(),
                                r.customerGstin(), BatchSalesReportService.qty(r.qty()),
                                BatchSalesReportService.qty(r.freeQty())))
                        .toList(),
                shown), sink);
    }

    private static List<String> cells(String... values) {
        return new ArrayList<>(java.util.Arrays.asList(values));
    }

    private static Map<String, Object> filters(UUID branchId, LocalDate from, LocalDate to, String search) {
        Map<String, Object> m = new LinkedHashMap<>();
        put(m, "branchId", branchId);
        put(m, "from", from);
        put(m, "to", to);
        put(m, "search", search);
        return m;
    }

    private static void put(Map<String, Object> m, String key, Object value) {
        if (value != null) {
            m.put(key, value);
        }
    }
}
