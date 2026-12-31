package com.setupsworks.marunthagam.modules.sales.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.sales.repository.WholesaleInvoiceStore;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * E-invoice management (/gst/e-invoices, WHS-06 / GST-06): the posted wholesale invoices with their e-invoice state (MADE: has an IRN; PENDING: to a registered
 * customer and none yet; NOT_REGISTERED: the customer has no GSTIN, so none is needed), whether e-invoicing applies and is switched on, and a bulk "make the
 * pending ones" that goes through {@link WholesaleInvoiceService#generateEInvoice} for each invoice in its own transaction, so one refusal never blocks the rest.
 * Needs sales.invoice.view to look and sales.invoice.einvoice to make. Builder's rules, confidence C.
 */
@Service
public class EInvoiceManagementService {

    public static final int BULK_MAX = 50;
    private static final List<String> STATUSES = List.of("PENDING", "MADE", "NOT_REGISTERED", "CANCELLED");

    @Schema(name = "EInvoiceRow")
    public record Row(UUID id, String docNo, LocalDate docDate, String customerName, String buyerGstin, String grandTotal, String status, String irn, java.time.Instant ackAt, String provider) {
    }

    @Schema(name = "EInvoiceSummary")
    public record Summary(long pending, long made, long notRegistered, boolean enabled, boolean applicable, String provider, int thresholdCrore, int turnoverCrore, boolean canMake, long cancelled) {
    }

    @Schema(name = "EInvoicePage")
    public record Page(List<Row> items, Summary summary, int page, int size, long totalItems, int totalPages) {
    }

    @Schema(name = "EInvoiceBulkResult")
    public record Outcome(UUID invoiceId, String docNo, boolean ok, String irn, String code, String message) {
    }

    @Schema(name = "EInvoiceBulk")
    public record Bulk(List<Outcome> results, int made, int failed) {
    }

    private final WholesaleInvoiceStore store;
    private final WholesaleInvoiceService invoices;
    private final SettingsFacade settings;
    private final PermissionChecker permissions;

    EInvoiceManagementService(WholesaleInvoiceStore store, WholesaleInvoiceService invoices, SettingsFacade settings, PermissionChecker permissions) {
        this.store = store;
        this.invoices = invoices;
        this.settings = settings;
        this.permissions = permissions;
    }

    @Transactional(readOnly = true)
    public Page list(String status, String q, LocalDate from, LocalDate to, int page, int size) {
        permissions.require("sales.invoice.view");
        UUID tenantId = TenantContext.requireTenantId();
        String st = status == null || status.isBlank() || status.equalsIgnoreCase("ALL") ? null : status.trim().toUpperCase(Locale.ROOT);
        if (st != null && !STATUSES.contains(st)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "EINVOICE_STATUS_INVALID", "Status must be PENDING, MADE, NOT_REGISTERED, CANCELLED or ALL.");
        }
        String search = q == null ? "" : q.trim().replaceAll("\\s+", " ");
        if (!search.isEmpty() && search.length() < 2) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "EINVOICE_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
        }
        if (from != null && to != null && from.isAfter(to)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "EINVOICE_DATE_RANGE_INVALID", "The 'from' date can't be after the 'to' date.");
        }
        String like = search.isEmpty() ? null : "%" + search.toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        long total = store.countEInvoices(tenantId, st, like, from, to);
        long offset = (long) page * size;
        List<Row> rows = offset >= total ? List.of() : store.eInvoices(tenantId, st, like, from, to, (int) offset, size).stream().map(r -> new Row(r.id(), r.docNo(), r.docDate(), r.customerName(), r.buyerGstin(),
                r.grandTotal().setScale(2, java.math.RoundingMode.HALF_UP).toPlainString(), r.cancelled() ? "CANCELLED" : r.irn() != null ? "MADE" : r.buyerGstin() == null || r.buyerGstin().isBlank() ? "NOT_REGISTERED" : "PENDING", r.irn(), r.ackAt(), r.provider())).toList();
        long[] c = store.eInvoiceCounts(tenantId);
        int threshold = settings.number("einvoice.threshold_crore");
        int turnover = settings.number("einvoice.turnover_crore");
        return new Page(rows, new Summary(c[0], c[1], c[2], settings.flag("einvoice.enabled"), turnover > threshold, settings.option("einvoice.provider"), threshold, turnover, permissions.has(WholesaleInvoiceService.EINVOICE), c[3]),
                page, size, total, (int) ((total + size - 1) / size));
    }

    /** Makes the e-invoices of the given invoices one by one; each result says whether it worked and, if not, why. Not transactional: each call is. */
    public Bulk makeMany(List<UUID> ids) {
        permissions.require(WholesaleInvoiceService.EINVOICE);
        if (ids == null || ids.isEmpty() || ids.size() > BULK_MAX) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "EINVOICE_BULK_SIZE_INVALID", "Choose 1 to " + BULK_MAX + " invoices.");
        }
        List<Outcome> out = new ArrayList<>();
        int made = 0;
        for (UUID id : ids.stream().distinct().toList()) {
            String docNo = null;
            try {
                var e = invoices.generateEInvoice(id);
                out.add(new Outcome(id, docNo, true, e.irn(), null, null));
                made++;
            } catch (MarunthagamException ex) {
                out.add(new Outcome(id, docNo, false, null, ex.code(), ex.getMessage()));
            }
        }
        return new Bulk(out, made, out.size() - made);
    }
}
