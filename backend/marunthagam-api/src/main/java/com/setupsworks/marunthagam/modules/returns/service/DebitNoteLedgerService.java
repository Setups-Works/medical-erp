package com.setupsworks.marunthagam.modules.returns.service;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.returns.api.DebitNoteLedgerSource;
import com.setupsworks.marunthagam.modules.returns.domain.DebitNoteStatus;
import com.setupsworks.marunthagam.modules.returns.repository.PurchaseDebitNoteRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** {@link DebitNoteLedgerSource} over the posted notes, oldest first. No permission check: the caller's module does that. */
@Service
class DebitNoteLedgerService implements DebitNoteLedgerSource {

    private final PurchaseDebitNoteRepository debitNotes;

    DebitNoteLedgerService(PurchaseDebitNoteRepository debitNotes) {
        this.debitNotes = debitNotes;
    }

    @Override
    @Transactional(readOnly = true)
    public List<LedgerDebitNote> postedDebitNotes(UUID tenantId, UUID supplierId) {
        return debitNotes.findByTenantIdAndPartyIdAndStatusOrderByDocDateAscIdAsc(tenantId, supplierId,
                DebitNoteStatus.POSTED).stream()
                .map(n -> new LedgerDebitNote(n.getId(), n.getDocNo(), n.getDocDate(), n.getPlace().getId(),
                        n.getPlace().getName(), n.getTotals().getGrand())).toList();
    }
}
