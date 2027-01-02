package com.setupsworks.marunthagam.modules.purchase.service;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.api.PurchaseGstFacts.InvoiceFacts;
import com.setupsworks.marunthagam.modules.purchase.api.PurchaseGstFacts;
import com.setupsworks.marunthagam.modules.purchase.mapper.PurchaseGstMapper;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseGstRepository;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseScope;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link PurchaseGstFacts} over {@link PurchaseGstRepository}. No permission check: the caller's module does that. */
@Service
class PurchaseGstFactsService implements PurchaseGstFacts {

    private final PurchaseGstRepository invoices;
    private final PurchaseGstMapper mapper;

    PurchaseGstFactsService(PurchaseGstRepository invoices, PurchaseGstMapper mapper) {
        this.invoices = invoices;
        this.mapper = mapper;
    }

    @Override
    @Transactional(readOnly = true)
    public List<InvoiceFacts> invoices(UUID tenantId, LocalDate from, LocalDate to, List<String> statuses,
            UUID branchId, int limit) {
        return withLines(tenantId, invoices.findInvoices(PurchaseScope.posted(tenantId, null, branchId, from, to),
                any(statuses), statuses(statuses), limit));
    }

    @Override
    @Transactional(readOnly = true)
    public long count(UUID tenantId, LocalDate from, LocalDate to, List<String> statuses, UUID branchId) {
        return invoices.count(PurchaseScope.posted(tenantId, null, branchId, from, to), any(statuses), statuses(statuses));
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<InvoiceFacts> invoice(UUID tenantId, UUID id) {
        return invoices.findInvoice(tenantId, id).map(h -> withLines(tenantId, List.of(h)).getFirst());
    }

    private List<InvoiceFacts> withLines(UUID tenantId, List<PurchaseGstRepository.Header> headers) {
        if (headers.isEmpty()) {
            return List.of();
        }
        Map<UUID, List<PurchaseGstRepository.Line>> lines = invoices.findLines(tenantId,
                headers.stream().map(PurchaseGstRepository.Header::getId).toList()).stream()
                .collect(Collectors.groupingBy(PurchaseGstRepository.Line::getInvoiceId));
        return headers.stream().map(h -> mapper.toInvoice(h, lines.getOrDefault(h.getId(), List.of()))).toList();
    }

    private static boolean any(List<String> statuses) {
        return statuses == null || statuses.isEmpty();
    }

    /** An empty list can't be bound, so "any" goes in as a value no invoice has. */
    private static List<String> statuses(List<String> statuses) {
        return any(statuses) ? List.of("-") : statuses;
    }
}
