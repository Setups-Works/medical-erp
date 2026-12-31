package com.setupsworks.marunthagam.modules.purchase.service;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.api.PurchaseGstFacts;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseGstQueries;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link PurchaseGstFacts} over {@link PurchaseGstQueries}. No permission check: the caller's module does that. */
@Service
class PurchaseGstFactsService implements PurchaseGstFacts {

    private final PurchaseGstQueries queries;

    PurchaseGstFactsService(PurchaseGstQueries queries) {
        this.queries = queries;
    }

    @Override
    @Transactional(readOnly = true)
    public List<InvoiceFacts> invoices(UUID tenantId, LocalDate from, LocalDate to, List<String> statuses,
            UUID branchId, int limit) {
        return queries.invoices(tenantId, from, to, statuses, branchId, limit);
    }

    @Override
    @Transactional(readOnly = true)
    public long count(UUID tenantId, LocalDate from, LocalDate to, List<String> statuses, UUID branchId) {
        return queries.count(tenantId, from, to, statuses, branchId);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<InvoiceFacts> invoice(UUID tenantId, UUID id) {
        return queries.invoice(tenantId, id);
    }
}
