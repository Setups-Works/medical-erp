package com.setupsworks.marunthagam.modules.reporting.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.api.PurchaseHistory;
import com.setupsworks.marunthagam.modules.purchase.api.PurchaseHistory.RegisterFilter;
import com.setupsworks.marunthagam.common.export.ReportExporter;
import com.setupsworks.marunthagam.common.export.ReportExporter.Export;
import com.setupsworks.marunthagam.common.export.ReportExporter.Sink;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;

/**
 * CSV downloads of the three purchase views (RPT-03 + RPT-16): invoices, medicine-wise and supplier-wise. Same
 * filters, same validation and same rows as the screens ({@link PurchaseReportService}), no paging; the file is
 * written by the shared {@link ReportExporter}. Needs {@code reporting.purchase.export}.
 *
 * <p>Money is the same exact 4 dp decimal text as the API ("1050.0000"), never a float. Totals are not a row of the
 * file: they would break a spreadsheet's column sums.
 */
@Service
public class PurchaseReportExportService {

    public static final String EXPORT = "reporting.purchase.export";

    private final PurchaseHistory history;
    private final ReportExporter exporter;
    private final PermissionChecker permissions;

    PurchaseReportExportService(PurchaseHistory history, ReportExporter exporter, PermissionChecker permissions) {
        this.history = history;
        this.exporter = exporter;
        this.permissions = permissions;
    }

    public long invoices(UUID supplierId, UUID branchId, LocalDate from, LocalDate to, String status, String q,
            Sink sink) {
        permissions.require(EXPORT);
        UUID tenantId = TenantContext.requireTenantId();
        PurchaseReportService.checkRange(from, to);
        RegisterFilter filter = new RegisterFilter(supplierId, branchId, from, to,
                PurchaseReportService.status(status), PurchaseReportService.search(q));
        Map<String, Object> shown = filters(supplierId, branchId, from, to);
        put(shown, "status", filter.status());
        put(shown, "search", filter.q());
        return exporter.export(new Export(EXPORT, "purchase-invoices", "the purchase invoices",
                List.of("Document no", "Document date", "Supplier", "Supplier invoice no", "Supplier invoice date",
                        "Status", "Branch", "Lines", "Taxable", "GST", "Discount", "Grand total"),
                () -> history.registerCount(tenantId, filter),
                (offset, limit) -> history.register(tenantId, filter, offset, limit).stream()
                        .map(r -> cells(r.docNo(), String.valueOf(r.docDate()), r.supplierName(),
                                r.supplierInvoiceNo(), r.supplierInvoiceDate() == null ? null
                                        : r.supplierInvoiceDate().toString(),
                                r.status(), r.branchName(), String.valueOf(r.lineCount()),
                                PurchaseReportService.money(r.taxable()), PurchaseReportService.money(r.tax()),
                                PurchaseReportService.money(r.discount()),
                                PurchaseReportService.money(r.grandTotal())))
                        .toList(),
                shown), sink);
    }

    public long items(UUID supplierId, UUID branchId, LocalDate from, LocalDate to, Sink sink) {
        permissions.require(EXPORT);
        UUID tenantId = TenantContext.requireTenantId();
        PurchaseReportService.checkRange(from, to);
        RegisterFilter filter = new RegisterFilter(supplierId, branchId, from, to, null, null);
        return exporter.export(new Export(EXPORT, "purchase-items", "the purchase report by medicine",
                List.of("Medicine code", "Medicine", "Quantity", "Free quantity", "Invoices", "Amount (taxable)"),
                () -> history.itemTotalsCount(tenantId, filter),
                (offset, limit) -> history.itemTotals(tenantId, filter, offset, limit).stream()
                        .map(r -> cells(r.itemCode(), r.itemName(), r.qty().toPlainString(),
                                r.freeQty().toPlainString(), String.valueOf(r.invoiceCount()),
                                PurchaseReportService.money(r.taxable())))
                        .toList(),
                filters(supplierId, branchId, from, to)), sink);
    }

    public long suppliers(UUID branchId, LocalDate from, LocalDate to, Sink sink) {
        permissions.require(EXPORT);
        UUID tenantId = TenantContext.requireTenantId();
        PurchaseReportService.checkRange(from, to);
        RegisterFilter filter = new RegisterFilter(null, branchId, from, to, null, null);
        return exporter.export(new Export(EXPORT, "purchase-suppliers", "the purchase report by supplier",
                List.of("Supplier", "Invoices", "Taxable", "GST", "Grand total", "Last purchase date"),
                () -> history.supplierTotalsCount(tenantId, filter),
                (offset, limit) -> history.supplierTotals(tenantId, filter, offset, limit).stream()
                        .map(r -> cells(r.supplierName(), String.valueOf(r.invoiceCount()),
                                PurchaseReportService.money(r.taxable()), PurchaseReportService.money(r.tax()),
                                PurchaseReportService.money(r.grandTotal()),
                                r.lastPurchaseDate() == null ? null : r.lastPurchaseDate().toString()))
                        .toList(),
                filters(null, branchId, from, to)), sink);
    }

    private static List<String> cells(String... values) {
        return new ArrayList<>(java.util.Arrays.asList(values));
    }

    private static Map<String, Object> filters(UUID supplierId, UUID branchId, LocalDate from, LocalDate to) {
        Map<String, Object> m = new LinkedHashMap<>();
        put(m, "supplierId", supplierId);
        put(m, "branchId", branchId);
        put(m, "from", from);
        put(m, "to", to);
        return m;
    }

    private static void put(Map<String, Object> m, String key, Object value) {
        if (value != null) {
            m.put(key, value);
        }
    }
}
