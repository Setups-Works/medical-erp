package com.setupsworks.marunthagam.modules.purchase.service;

import java.util.Arrays;
import java.util.stream.Collectors;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseInvoice;
import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseInvoiceStatus;
import com.setupsworks.marunthagam.modules.purchase.dto.request.PurchaseInvoiceFilter;
import com.setupsworks.marunthagam.modules.purchase.dto.response.PurchaseInvoicePageResponse;
import com.setupsworks.marunthagam.modules.purchase.mapper.PurchaseInvoiceMapper;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseInvoiceRepository;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseInvoiceSpecifications;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Purchase invoices (PUR-02, /purchase/invoices): the list.
 *
 * <p>Rules (⚠ Prakalya to confirm; also in the module AGENTS.md): drafts are listed here (the supplier register hides
 * them) and reversed invoices keep their place with their status; invoices of every branch of the tenant are listed; the
 * search matches the document number, the supplier's invoice number or the supplier's name.
 */
@Service
public class PurchaseInvoiceService {

    private static final int MIN_SEARCH = 2;
    /** Newest first by invoice date, ties by id (UUIDv7, time-ordered) so pages never overlap. */
    private static final Sort NEWEST = Sort.by(Sort.Order.desc("docDate"), Sort.Order.desc("id"));

    private final PurchaseInvoiceRepository invoices;
    private final PurchaseInvoiceMapper mapper;

    PurchaseInvoiceService(PurchaseInvoiceRepository invoices, PurchaseInvoiceMapper mapper) {
        this.invoices = invoices;
        this.mapper = mapper;
    }

    @Transactional(readOnly = true)
    public PurchaseInvoicePageResponse list(PurchaseInvoiceFilter f, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        String search = f.q() == null ? "" : SearchText.tidy(f.q());
        if (!search.isEmpty() && search.length() < MIN_SEARCH) {
            throw PurchaseErrors.invalid("PURCHASE_SEARCH_TOO_SHORT",
                    "Type at least " + MIN_SEARCH + " letters to search.");
        }
        if (f.from() != null && f.to() != null && f.from().isAfter(f.to())) {
            throw PurchaseErrors.invalid("PURCHASE_INVOICE_DATE_RANGE_INVALID",
                    "The 'from' date can't be after the 'to' date.");
        }
        String status = f.status() == null || f.status().isBlank() ? null : status(f.status()).name();
        Page<PurchaseInvoice> found = invoices.findAll(PurchaseInvoiceSpecifications.matching(tenantId, status,
                f.supplierId(), f.branchId(), search.isEmpty() ? null : SearchText.contains(search), f.from(),
                f.to()), Paging.at(page, size).withSort(NEWEST));
        return new PurchaseInvoicePageResponse(found.map(mapper::toSummary).getContent(), page, size,
                found.getTotalElements(), found.getTotalPages());
    }

    private static PurchaseInvoiceStatus status(String text) {
        return PurchaseInvoiceStatus.parse(text).orElseThrow(() -> PurchaseErrors.invalid(
                "PURCHASE_INVOICE_STATUS_INVALID", "Status must be one of "
                        + Arrays.stream(PurchaseInvoiceStatus.values()).map(Enum::name)
                                .collect(Collectors.joining(", ")) + ".", "status"));
    }
}
