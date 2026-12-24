package com.setupsworks.marunthagam.modules.returns.service;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.returns.api.DebitNoteLedgerSource;
import com.setupsworks.marunthagam.modules.returns.repository.DebitNoteLedgerQueries;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link DebitNoteLedgerSource} over {@link DebitNoteLedgerQueries}. No permission check: the caller's module does that. */
@Service
class DebitNoteLedgerService implements DebitNoteLedgerSource {

    private final DebitNoteLedgerQueries queries;

    DebitNoteLedgerService(DebitNoteLedgerQueries queries) {
        this.queries = queries;
    }

    @Override
    @Transactional(readOnly = true)
    public List<LedgerDebitNote> postedDebitNotes(UUID tenantId, UUID supplierId) {
        return queries.postedDebitNotes(tenantId, supplierId);
    }
}
