package com.setupsworks.marunthagam.modules.returns.service;

import java.time.LocalDate;
import java.util.Collection;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.returns.api.CustomerCreditNotes;
import com.setupsworks.marunthagam.modules.returns.repository.CustomerCreditNoteQueries;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link CustomerCreditNotes} over {@link CustomerCreditNoteQueries}. No permission check: the caller's module does that. */
@Service
class CustomerCreditNotesService implements CustomerCreditNotes {

    private final CustomerCreditNoteQueries queries;

    CustomerCreditNotesService(CustomerCreditNoteQueries queries) {
        this.queries = queries;
    }

    @Override
    @Transactional(readOnly = true)
    public NoteTotals totals(UUID tenantId, UUID customerId, Collection<UUID> branchIds) {
        return queries.totals(tenantId, customerId, branchIds);
    }

    @Override
    @Transactional(readOnly = true)
    public NotePage notes(UUID tenantId, UUID customerId, Collection<UUID> branchIds, LocalDate from, LocalDate to,
            int offset, int limit) {
        return queries.notes(tenantId, customerId, branchIds, from, to, offset, limit);
    }
}
