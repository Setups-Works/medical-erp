package com.setupsworks.marunthagam.modules.reporting.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.party.api.SupplierLookup;
import com.setupsworks.marunthagam.modules.party.api.SupplierLookup.SupplierRef;
import com.setupsworks.marunthagam.modules.purchase.api.PurchaseHistory;
import com.setupsworks.marunthagam.modules.purchase.api.PurchaseHistory.Totals;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The supplier purchase register (/masters/suppliers/[id]/purchases, RPT-03): one supplier's purchase invoices and,
 * item-wise, what was bought. Read-only; needs {@code reporting.purchase.view}. A customer, a doctor, an unknown id
 * and another tenant's supplier all answer the same 404.
 */
@Service
public class SupplierPurchaseService {

    public static final String VIEW = "reporting.purchase.view";

    private final SupplierLookup suppliers;
    private final PurchaseHistory history;
    private final PermissionChecker permissions;

    SupplierPurchaseService(SupplierLookup suppliers, PurchaseHistory history, PermissionChecker permissions) {
        this.suppliers = suppliers;
        this.history = history;
        this.permissions = permissions;
    }

    public record PurchaseSupplier(UUID id, String code, String name, String gstin, boolean active) {
    }

    /** Posted invoices in the range (reversed ones are not counted). Money is a decimal string, never a float. */
    public record PurchaseSummary(long invoiceCount, String taxable, String tax, String discount, String grandTotal) {
    }

    public record PurchaseInvoiceRow(UUID id, String docNo, LocalDate docDate, String supplierInvoiceNo,
            LocalDate supplierInvoiceDate, String status, String branchName, int lineCount, String taxable,
            String tax, String grandTotal) {
    }

    public record PurchaseItemRow(UUID itemId, String itemCode, String itemName, String qty, String freeQty,
            long invoiceCount, String taxable, String tax, String total, LocalDate lastPurchaseDate) {
    }

    public record SupplierInvoicePage(PurchaseSupplier supplier, PurchaseSummary summary,
            List<PurchaseInvoiceRow> items, int page, int size, long totalItems, int totalPages) {
    }

    public record SupplierItemPage(PurchaseSupplier supplier, List<PurchaseItemRow> items, int page, int size,
            long totalItems, int totalPages) {
    }

    @Transactional(readOnly = true)
    public SupplierInvoicePage invoices(UUID supplierId, LocalDate from, LocalDate to, String status, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        PurchaseSupplier supplier = supplier(tenantId, supplierId);
        checkRange(from, to);
        String wanted = status(status);
        Totals t = history.totals(tenantId, supplierId, from, to);
        long total = history.countInvoices(tenantId, supplierId, from, to, wanted);
        // long maths: page * size from the query string must not wrap; past the end is simply empty.
        long offset = (long) page * size;
        List<PurchaseInvoiceRow> rows = offset >= total ? List.of()
                : history.invoices(tenantId, supplierId, from, to, wanted, (int) offset, size).stream()
                        .map(SupplierPurchaseService::row).toList();
        return new SupplierInvoicePage(supplier, new PurchaseSummary(t.invoiceCount(), money(t.taxable()), money(t.tax()),
                money(t.discount()), money(t.grandTotal())), rows, page, size, total, pages(total, size));
    }

    @Transactional(readOnly = true)
    public SupplierItemPage items(UUID supplierId, LocalDate from, LocalDate to, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        PurchaseSupplier supplier = supplier(tenantId, supplierId);
        checkRange(from, to);
        long total = history.countItems(tenantId, supplierId, from, to);
        long offset = (long) page * size;
        List<PurchaseItemRow> rows = offset >= total ? List.of()
                : history.items(tenantId, supplierId, from, to, (int) offset, size).stream()
                        .map(SupplierPurchaseService::row).toList();
        return new SupplierItemPage(supplier, rows, page, size, total, pages(total, size));
    }

    private PurchaseSupplier supplier(UUID tenantId, UUID id) {
        SupplierRef s = suppliers.find(tenantId, id).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "PARTY_SUPPLIER_NOT_FOUND", "This supplier doesn't exist."));
        return new PurchaseSupplier(s.id(), s.code(), s.name(), s.gstin(), s.active());
    }

    private static PurchaseInvoiceRow row(PurchaseHistory.PurchaseInvoiceRow r) {
        return new PurchaseInvoiceRow(r.id(), r.docNo(), r.docDate(), r.supplierInvoiceNo(), r.supplierInvoiceDate(),
                r.status(), r.branchName(), r.lineCount(), money(r.taxable()), money(r.tax()), money(r.grandTotal()));
    }

    private static PurchaseItemRow row(PurchaseHistory.PurchaseItemRow r) {
        return new PurchaseItemRow(r.itemId(), r.itemCode(), r.itemName(), r.qty().toPlainString(),
                r.freeQty().toPlainString(), r.invoiceCount(), money(r.taxable()), money(r.tax()), money(r.total()),
                r.lastPurchaseDate());
    }

    /** numeric(18,4) as the exact decimal string the API sends everywhere ("1050.0000"). */
    private static String money(BigDecimal v) {
        return v.setScale(4, RoundingMode.UNNECESSARY).toPlainString();
    }

    private static void checkRange(LocalDate from, LocalDate to) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "REPORTING_RANGE_INVALID",
                    "The From date must be on or before the To date.");
        }
    }

    private static String status(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        String s = status.trim().toUpperCase(Locale.ROOT);
        if (!s.equals(PurchaseHistory.POSTED) && !s.equals(PurchaseHistory.REVERSED)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "REPORTING_STATUS_INVALID",
                    "Choose Posted or Reversed.");
        }
        return s;
    }

    private static int pages(long total, int size) {
        return (int) ((total + size - 1) / size);
    }
}
