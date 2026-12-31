package com.setupsworks.marunthagam.modules.returns.service;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.returns.domain.DebitNoteStatus;
import com.setupsworks.marunthagam.modules.returns.domain.PurchaseDebitNote;
import com.setupsworks.marunthagam.modules.returns.dto.response.DebitNoteDetailResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.DebitNoteOptionsResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.DebitNotePageResponse;
import com.setupsworks.marunthagam.modules.returns.mapper.DebitNoteMapper;
import com.setupsworks.marunthagam.modules.returns.repository.PurchaseDebitNoteRepository;
import com.setupsworks.marunthagam.modules.returns.repository.PurchaseReturnSpecifications;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Debit notes raised on suppliers (RET-03, /purchase/debit-notes): the list and one note. Reading needs
 * {@code returns.debitnote.view} (checked on the controller). Tenant from the token only. Nothing is written here: raising a debit note needs a
 * posted purchase return, the signed-off GST rules (R-08) and the supplier ledger, none of which exist yet.
 */
@Service
public class DebitNoteService {

    static final int MIN_SEARCH = 2;

    private final PurchaseDebitNoteRepository debitNotes;
    private final LookupLists lookups;
    private final DebitNoteMapper mapper;

    DebitNoteService(PurchaseDebitNoteRepository debitNotes, LookupLists lookups, DebitNoteMapper mapper) {
        this.debitNotes = debitNotes;
        this.lookups = lookups;
        this.mapper = mapper;
    }

    /** The list filters as the API receives them (all optional). */
    public record Filters(String status, UUID supplierId, String q, LocalDate from, LocalDate to) {
    }

    @Transactional(readOnly = true)
    public DebitNotePageResponse list(Filters f, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        String search = f.q() == null ? "" : SearchText.tidy(f.q());
        if (!search.isEmpty() && search.length() < MIN_SEARCH) {
            throw invalid("RETURNS_SEARCH_TOO_SHORT", "Type at least " + MIN_SEARCH + " letters to search.");
        }
        if (f.from() != null && f.to() != null && f.from().isAfter(f.to())) {
            throw invalid("RETURNS_DATE_RANGE_INVALID", "The 'from' date can't be after the 'to' date.");
        }
        DebitNoteStatus status = f.status() == null || f.status().isBlank() ? null
                : DebitNoteStatus.parse(f.status())
                        .orElseThrow(() -> invalid("RETURNS_STATUS_INVALID", "Choose a status from the list."));
        Page<PurchaseDebitNote> found = debitNotes.findAll(PurchaseReturnSpecifications.debitNotes(tenantId,
                new PurchaseReturnSpecifications.Filter(status, f.supplierId(), null, null,
                        search.isEmpty() ? null : search, f.from(), f.to())), Paging.at(page, size));
        return new DebitNotePageResponse(found.map(mapper::toSummary).getContent(), page, size,
                found.getTotalElements(), found.getTotalPages());
    }

    @Transactional(readOnly = true)
    public DebitNoteDetailResponse get(UUID id) {
        PurchaseDebitNote note = debitNotes.findByTenantIdAndId(TenantContext.requireTenantId(), id)
                .orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND, "RETURNS_DEBIT_NOTE_NOT_FOUND",
                        "This debit note isn't there."));
        return mapper.toDetail(note, note.getPurchaseReturn() == null ? null : reason(note.getPurchaseReturn().getReason()));
    }

    private String reason(String code) {
        return lookups.options(PurchaseReturnService.REASONS).stream().filter(o -> o.code().equals(code))
                .map(LookupLists.LookupItem::label).findFirst().orElse(code);
    }

    @Transactional(readOnly = true)
    public DebitNoteOptionsResponse options() {
        return new DebitNoteOptionsResponse(Arrays.stream(DebitNoteStatus.values()).map(Enum::name).toList());
    }

    private static MarunthagamException invalid(String code, String message) {
        return new MarunthagamException(ErrorKind.INVALID, code, message);
    }
}
