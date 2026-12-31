package com.setupsworks.marunthagam.modules.returns.service;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.returns.api.CreditNoteLedgerSource;
import com.setupsworks.marunthagam.modules.returns.repository.CreditNoteLedgerQueries;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link CreditNoteLedgerSource} over {@link CreditNoteLedgerQueries}. No permission check: the caller's module does that. */
@Service
class CreditNoteLedgerService implements CreditNoteLedgerSource {

    private final CreditNoteLedgerQueries queries;

    CreditNoteLedgerService(CreditNoteLedgerQueries queries) {
        this.queries = queries;
    }

    @Override
    @Transactional(readOnly = true)
    public List<LedgerCreditNote> postedCreditNotes(UUID tenantId, UUID customerId) {
        return queries.postedCreditNotes(tenantId, customerId);
    }

    @Override
    @Transactional(readOnly = true)
    public java.util.Map<UUID, List<LedgerCreditNote>> postedCreditNotesOf(UUID tenantId,
            java.util.Collection<UUID> customerIds) {
        return queries.postedCreditNotesOf(tenantId, customerIds);
    }
}
