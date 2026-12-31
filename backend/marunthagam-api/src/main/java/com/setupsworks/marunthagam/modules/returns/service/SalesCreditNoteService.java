package com.setupsworks.marunthagam.modules.returns.service;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.modules.returns.domain.CreditNoteActionKey;
import com.setupsworks.marunthagam.modules.returns.domain.SalesCreditNote;
import com.setupsworks.marunthagam.modules.returns.domain.SalesCreditNoteRules;
import com.setupsworks.marunthagam.modules.returns.domain.SalesCreditNoteStatus;
import com.setupsworks.marunthagam.modules.returns.dto.response.SalesCreditNoteActionResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.SalesCreditNoteDetailResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.SalesCreditNoteOptionsResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.SalesCreditNotePageResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.SalesCreditNoteTotalsResponse;
import com.setupsworks.marunthagam.modules.returns.mapper.AmountText;
import com.setupsworks.marunthagam.modules.returns.mapper.SalesCreditNoteMapper;
import com.setupsworks.marunthagam.modules.returns.repository.NetTotals;
import com.setupsworks.marunthagam.modules.returns.repository.ReturnLabelRepository;
import com.setupsworks.marunthagam.modules.returns.repository.ReturnPartyRepository;
import com.setupsworks.marunthagam.modules.returns.repository.ReturnPlaceRepository;
import com.setupsworks.marunthagam.modules.returns.repository.SalesCreditNoteRepository;
import com.setupsworks.marunthagam.modules.returns.repository.SalesCreditNoteSpecifications;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.data.domain.Page;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Credit notes given to customers (RET-02, /sales/credit-notes "Customer adjustments"): the list and one note, read
 * side only. A note is raised and settled by posting a sales return ({@link ReturnPostingService}) or as a
 * rate-difference note; {@link CreditNotePrintService} prints it. Reading needs {@code returns.creditnote.view} (checked on the controller). Tenant from the token only.
 *
 * <p>Rules this task set itself (Prakalya to confirm; also in the module AGENTS.md):
 * <ul>
 * <li>All statuses are listed, drafts included; the status filter narrows to one.</li>
 * <li>The summary covers the whole filtered set, not just the page: {@code noteCount}, {@code netTotal} (POSTED notes
 * only) and {@code draftCount}.</li>
 * <li>Notes of every branch of the tenant are listed, with the branch (no user-branch scoping of reads yet).</li>
 * <li>The search matches the note number, the customer's name and the sales return number.</li>
 * <li>A branch or customer that is not the tenant's is a 404, not an empty list.</li>
 * <li>The statutory time limit for issuing a GST credit note (R-08) is unconfirmed, so it is not enforced.</li>
 * </ul>
 */
@Service
public class SalesCreditNoteService {

    private final SalesCreditNoteRepository creditNotes;
    private final NetTotals totals;
    private final ReturnPlaceRepository places;
    private final ReturnPartyRepository parties;
    private final LookupLists lookups;
    private final ReturnLabelRepository names;
    private final SalesCreditNoteMapper mapper;
    private final PermissionChecker permissions;

    SalesCreditNoteService(SalesCreditNoteRepository creditNotes, NetTotals totals, ReturnPlaceRepository places,
            ReturnPartyRepository parties, LookupLists lookups, ReturnLabelRepository names,
            SalesCreditNoteMapper mapper,
            PermissionChecker permissions) {
        this.creditNotes = creditNotes;
        this.totals = totals;
        this.places = places;
        this.parties = parties;
        this.lookups = lookups;
        this.names = names;
        this.mapper = mapper;
        this.permissions = permissions;
    }

    /** The list filters as the API receives them (all optional). */
    public record Filters(String q, String status, UUID partyId, UUID branchId, String settleMode, LocalDate from,
            LocalDate to) {
    }

    // ------------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public SalesCreditNotePageResponse list(Filters f, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        String search = SalesCreditNoteRules.normaliseSearch(f.q());
        if (SalesCreditNoteRules.searchTooShort(search)) {
            throw new MarunthagamException(ErrorKind.INVALID, "RETURNS_CREDIT_NOTE_SEARCH_TOO_SHORT",
                    "Type at least " + SalesCreditNoteRules.MIN_SEARCH + " letters to search.")
                    .setProperty("field", "q");
        }
        SalesCreditNoteStatus status = null;
        String wantedStatus = SalesCreditNoteRules.blankToNull(f.status());
        if (wantedStatus != null) {
            status = SalesCreditNoteStatus.parse(wantedStatus).orElseThrow(() -> new MarunthagamException(
                    ErrorKind.INVALID, "RETURNS_CREDIT_NOTE_STATUS_INVALID", "Choose a status from the list.")
                    .setProperty("field", "status"));
        }
        if (!SalesCreditNoteRules.rangeValid(f.from(), f.to())) {
            throw new MarunthagamException(ErrorKind.INVALID, "RETURNS_CREDIT_NOTE_DATE_RANGE_INVALID",
                    "The 'from' date can't be after the 'to' date.").setProperty("field", "from");
        }
        String settle = SalesCreditNoteRules.blankToNull(f.settleMode());
        if (settle != null) {
            if (!lookups.contains(RateNoteService.SETTLE_MODES, settle)) {
                throw new MarunthagamException(ErrorKind.INVALID, "RETURNS_CREDIT_NOTE_SETTLE_MODE_INVALID",
                        "Choose a settlement from the list.").setProperty("field", "settleMode");
            }
        }
        if (f.branchId() != null && !places.existsByTenantIdAndId(tenantId, f.branchId())) {
            throw new MarunthagamException(ErrorKind.NOT_FOUND, "RETURNS_CREDIT_NOTE_BRANCH_NOT_FOUND",
                    "This branch doesn't exist.");
        }
        if (f.partyId() != null && !parties.existsCustomer(tenantId, f.partyId())) {
            throw new MarunthagamException(ErrorKind.NOT_FOUND, "RETURNS_CREDIT_NOTE_CUSTOMER_NOT_FOUND",
                    "This customer doesn't exist.");
        }
        Specification<SalesCreditNote> filter = SalesCreditNoteSpecifications.matching(tenantId,
                new SalesCreditNoteSpecifications.Filter(status, f.partyId(), f.branchId(), settle, search, f.from(),
                        f.to()));
        NetTotals.Totals sum = totals.of(SalesCreditNote.class, filter, SalesCreditNoteStatus.POSTED,
                SalesCreditNoteStatus.DRAFT);
        Page<SalesCreditNote> found = creditNotes.findAll(filter, Paging.at(page, size));
        Map<String, String> labels = labels();
        return new SalesCreditNotePageResponse(found.map(n -> mapper.toSummary(n, label(labels, n))).getContent(), page,
                size, found.getTotalElements(), found.getTotalPages(),
                new SalesCreditNoteTotalsResponse(sum.count(), AmountText.money(sum.net()), sum.drafts()), actions());
    }

    @Transactional(readOnly = true)
    public SalesCreditNoteDetailResponse get(UUID id) {
        return load(id);
    }

    /** One note of the caller's tenant; the caller checks its own permission. */
    SalesCreditNoteDetailResponse load(UUID id) {
        return detail(creditNotes.findByTenantIdAndId(TenantContext.requireTenantId(), id)
                .orElseThrow(SalesCreditNoteService::notFound));
    }

    static MarunthagamException notFound() {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "RETURNS_CREDIT_NOTE_NOT_FOUND",
                "This credit note isn't there.");
    }

    @Transactional(readOnly = true)
    public SalesCreditNoteOptionsResponse options() {
        return new SalesCreditNoteOptionsResponse(Arrays.stream(SalesCreditNoteStatus.values()).map(Enum::name).toList(),
                lookups.options(RateNoteService.SETTLE_MODES).stream().map(mapper::toSettle).toList());
    }

    // ------------------------------------------------------------------ mapping

    private List<SalesCreditNoteActionResponse> actions() {
        boolean canPrint = permissions.has(CreditNotePrintService.PRINT);
        return Arrays.stream(CreditNoteActionKey.values())
                .map(k -> new SalesCreditNoteActionResponse(k, k == CreditNoteActionKey.PRINT && canPrint, k.reason())).toList();
    }

    /** What the screen shows of a note whose return and invoice are read. */
    SalesCreditNoteDetailResponse detail(SalesCreditNote note) {
        return mapper.toDetail(note, label(labels(), note));
    }

    private Map<String, String> labels() {
        return names.of(RateNoteService.SETTLE_MODES);
    }

    /** Null while a draft has no settlement. */
    private static String label(Map<String, String> labels, SalesCreditNote note) {
        return note.getSettleMode() == null ? null : labels.getOrDefault(note.getSettleMode(), note.getSettleMode());
    }
}
