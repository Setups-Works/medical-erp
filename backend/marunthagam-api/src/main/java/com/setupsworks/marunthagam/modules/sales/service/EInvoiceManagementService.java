package com.setupsworks.marunthagam.modules.sales.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.sales.dto.request.EInvoiceBulkRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.EInvoiceBulkResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.EInvoiceOutcomeResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.EInvoicePageResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.EInvoiceSummaryResponse;
import com.setupsworks.marunthagam.modules.sales.mapper.EInvoiceMapper;
import com.setupsworks.marunthagam.modules.sales.repository.EInvoiceRepository;
import com.setupsworks.marunthagam.modules.sales.repository.EInvoiceRepository.EInvoiceRow;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.data.domain.Page;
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
    private static final LocalDate LAST_DAY = LocalDate.of(9999, 12, 31);
    private static final List<String> STATUSES = List.of("PENDING", "MADE", "NOT_REGISTERED", "CANCELLED");

    private final EInvoiceRepository invoicesByState;
    private final EInvoiceMapper mapper;
    private final WholesaleInvoiceService invoices;
    private final SettingsFacade settings;
    private final PermissionChecker permissions;

    EInvoiceManagementService(EInvoiceRepository invoicesByState, EInvoiceMapper mapper, WholesaleInvoiceService invoices, SettingsFacade settings, PermissionChecker permissions) {
        this.invoicesByState = invoicesByState;
        this.mapper = mapper;
        this.invoices = invoices;
        this.settings = settings;
        this.permissions = permissions;
    }

    @Transactional(readOnly = true)
    public EInvoicePageResponse list(String status, String q, LocalDate from, LocalDate to, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        String st = status == null || status.isBlank() || status.equalsIgnoreCase("ALL") ? "ALL" : status.trim().toUpperCase(Locale.ROOT);
        if (!st.equals("ALL") && !STATUSES.contains(st)) {
            throw new MarunthagamException(ErrorKind.INVALID, "EINVOICE_STATUS_INVALID", "Status must be PENDING, MADE, NOT_REGISTERED, CANCELLED or ALL.");
        }
        String search = q == null ? "" : q.trim().replaceAll("\\s+", " ");
        if (!search.isEmpty() && search.length() < 2) {
            throw new MarunthagamException(ErrorKind.INVALID, "EINVOICE_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
        }
        if (from != null && to != null && from.isAfter(to)) {
            throw new MarunthagamException(ErrorKind.INVALID, "EINVOICE_DATE_RANGE_INVALID", "The 'from' date can't be after the 'to' date.");
        }
        Page<EInvoiceRow> found = invoicesByState.search(tenantId, st, search.isEmpty() ? "%" : SearchText.contains(search), from == null ? LocalDate.EPOCH : from,
                to == null ? LAST_DAY : to, Paging.at(page, size));
        EInvoiceRepository.Counts c = invoicesByState.countStates(tenantId);
        int threshold = settings.number("einvoice.threshold_crore");
        int turnover = settings.number("einvoice.turnover_crore");
        return new EInvoicePageResponse(found.map(mapper::toRow).getContent(), new EInvoiceSummaryResponse(c.getPending(), c.getMade(), c.getNotRegistered(), settings.flag("einvoice.enabled"), turnover > threshold, settings.option("einvoice.provider"), threshold, turnover, permissions.has(WholesaleInvoiceService.EINVOICE), c.getCancelled()),
                page, size, found.getTotalElements(), found.getTotalPages());
    }

    /** Makes the e-invoices of the given invoices one by one; each result says whether it worked and, if not, why. Not transactional: each call is. */
    public EInvoiceBulkResponse makeMany(EInvoiceBulkRequest in) {
        List<UUID> ids = in.invoiceIds();
        if (ids == null || ids.isEmpty() || ids.size() > BULK_MAX) {
            throw new MarunthagamException(ErrorKind.INVALID, "EINVOICE_BULK_SIZE_INVALID", "Choose 1 to " + BULK_MAX + " invoices.");
        }
        List<EInvoiceOutcomeResponse> out = new ArrayList<>();
        int made = 0;
        for (UUID id : ids.stream().distinct().toList()) {
            String docNo = null;
            try {
                var e = invoices.generateEInvoice(id);
                out.add(new EInvoiceOutcomeResponse(id, docNo, true, e.irn(), null, null));
                made++;
            } catch (MarunthagamException ex) {
                out.add(new EInvoiceOutcomeResponse(id, docNo, false, null, ex.code(), ex.getMessage()));
            }
        }
        return new EInvoiceBulkResponse(out, made, out.size() - made);
    }
}
