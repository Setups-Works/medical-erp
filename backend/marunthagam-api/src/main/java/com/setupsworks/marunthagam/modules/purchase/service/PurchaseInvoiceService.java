package com.setupsworks.marunthagam.modules.purchase.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseInvoiceStatus;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseInvoiceStore;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseOrderStore;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Purchase invoices (PUR-02, /purchase/invoices), read side only: the list. Nothing writes invoices yet (entry,
 * posting and reversal are later tasks), so in practice the list is empty.
 *
 * <p>Rules this task set itself (⚠ Prakalya to confirm; also in the module AGENTS.md):
 * <ul>
 * <li>Drafts ARE listed on this page (the supplier register hides them); reversed invoices are listed with their
 * status.</li>
 * <li>Invoices of every branch of the tenant are listed, with the branch (no user-branch scoping of reads yet).</li>
 * <li>The search matches the document number, the supplier's invoice number or the supplier's name.</li>
 * </ul>
 */
@Service
public class PurchaseInvoiceService {

    public static final String VIEW = "purchase.invoice.view";
    static final int MIN_SEARCH = 2;
    /** Money is shown at the stored scale: numeric(18,4). */
    static final int MONEY_SCALE = 4;

    private final PurchaseInvoiceStore store;
    private final PermissionChecker permissions;

    PurchaseInvoiceService(PurchaseInvoiceStore store, PermissionChecker permissions) {
        this.store = store;
        this.permissions = permissions;
    }

    @Schema(name = "PurchaseInvoiceSummary")
    public record InvoiceSummary(UUID id, UUID branchId, String branchName, String docNo, LocalDate docDate,
            UUID supplierId, String supplierName, String supplierInvoiceNo, LocalDate supplierInvoiceDate,
            String status, String taxableTotal, String taxTotal, String discountTotal, String grandTotal,
            long version) {
    }

    /** API_GUIDELINES.md page envelope. */
    @Schema(name = "PurchaseInvoicePage")
    public record InvoicePage(List<InvoiceSummary> items, int page, int size, long totalItems, int totalPages) {
    }

    public record Filters(String status, UUID supplierId, UUID branchId, String q, LocalDate from, LocalDate to) {
    }

    @Transactional(readOnly = true)
    public InvoicePage list(Filters f, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String search = f.q() == null ? null : f.q().trim().replaceAll("\\s+", " ");
        if (search != null && search.isEmpty()) {
            search = null;
        }
        if (search != null && search.length() < MIN_SEARCH) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PURCHASE_SEARCH_TOO_SHORT",
                    "Type at least " + MIN_SEARCH + " letters to search.");
        }
        if (f.from() != null && f.to() != null && f.from().isAfter(f.to())) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PURCHASE_INVOICE_DATE_RANGE_INVALID",
                    "The 'from' date can't be after the 'to' date.");
        }
        String status = f.status() == null || f.status().isBlank() ? null : status(f.status()).name();
        PurchaseInvoiceStore.Filter filter = new PurchaseInvoiceStore.Filter(status, f.supplierId(), f.branchId(),
                search == null ? null : PurchaseOrderStore.likePattern(search), f.from(), f.to());
        long total = store.count(tenantId, filter);
        long offset = (long) page * size; // long maths: page * size from the query string must not wrap
        List<InvoiceSummary> rows = offset >= total ? List.of()
                : store.page(tenantId, filter, (int) offset, size).stream().map(PurchaseInvoiceService::summary)
                        .toList();
        return new InvoicePage(rows, page, size, total, (int) ((total + size - 1) / size));
    }

    private static PurchaseInvoiceStatus status(String text) {
        return PurchaseInvoiceStatus.parse(text).orElseThrow(() -> new MarunthagamException(HttpStatus.BAD_REQUEST,
                "PURCHASE_INVOICE_STATUS_INVALID", "Status must be one of "
                        + Arrays.stream(PurchaseInvoiceStatus.values()).map(Enum::name)
                                .collect(Collectors.joining(", ")) + ".").setProperty("field", "status"));
    }

    private static InvoiceSummary summary(PurchaseInvoiceStore.Row r) {
        return new InvoiceSummary(r.id(), r.branchId(), r.branchName(), r.docNo(), r.docDate(), r.supplierId(),
                r.supplierName(), r.supplierInvoiceNo(), r.supplierInvoiceDate(), r.status(), money(r.taxableTotal()),
                money(r.taxTotal()), money(r.discountTotal()), money(r.grandTotal()), r.version());
    }

    private static String money(BigDecimal v) {
        return v.setScale(MONEY_SCALE, RoundingMode.HALF_UP).toPlainString();
    }
}
