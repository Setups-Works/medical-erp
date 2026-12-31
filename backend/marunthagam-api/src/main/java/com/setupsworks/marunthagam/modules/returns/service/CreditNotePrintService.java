package com.setupsworks.marunthagam.modules.returns.service;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.returns.domain.CreditNotePrint;
import com.setupsworks.marunthagam.modules.returns.domain.ReturnStaff;
import com.setupsworks.marunthagam.modules.returns.domain.SalesCreditNote;
import com.setupsworks.marunthagam.modules.returns.domain.SalesCreditNoteStatus;
import com.setupsworks.marunthagam.modules.returns.dto.response.CreditNotePrintCopyResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.CreditNotePrintLineResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.CreditNotePrintResultResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.CreditNotePrintSupplierResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.CreditNotePrintViewResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.SalesCreditNoteDetailResponse;
import com.setupsworks.marunthagam.modules.returns.mapper.CreditNotePrintMapper;
import com.setupsworks.marunthagam.modules.returns.repository.CreditNotePrintRepository;
import com.setupsworks.marunthagam.modules.returns.repository.RateNoteLineRepository;
import com.setupsworks.marunthagam.modules.returns.repository.ReturnStaffRepository;
import com.setupsworks.marunthagam.modules.returns.repository.SalesCreditNoteRepository;
import com.setupsworks.marunthagam.modules.returns.repository.SalesReturnLineRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.PracticeCompanies;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Print a sales credit note (/sales/credit-notes, RET-02). The paper carries what CGST Rule 53(1A) lists: supplier,
 * nature of the document, number, date, recipient, the original invoice, taxable value, rate, tax and a signature.
 *
 * <p>Only a POSTED note is printed. Copy 1 is the original, copy 2 onwards says "Duplicate copy" (the invoice's rule);
 * numbers are given one after the other under a lock on the note. A retry with the same Idempotency-Key returns the
 * copy it made. A practice company's note says so on the paper.
 */
@Service
public class CreditNotePrintService {

    public static final String PRINT = "returns.creditnote.print";
    static final int HISTORY_LIMIT = 20;

    private final SalesCreditNoteService notes;
    private final SalesCreditNoteRepository creditNotes;
    private final CreditNotePrintRepository prints;
    private final SalesReturnLineRepository goods;
    private final RateNoteLineRepository rateLines;
    private final ReturnStaffRepository staff;
    private final CreditNotePrintMapper mapper;
    private final SettingsFacade settings;
    private final PracticeCompanies practice;
    private final AuditRecorder audit;
    private final Clock clock;

    CreditNotePrintService(SalesCreditNoteService notes, SalesCreditNoteRepository creditNotes,
            CreditNotePrintRepository prints, SalesReturnLineRepository goods, RateNoteLineRepository rateLines,
            ReturnStaffRepository staff, CreditNotePrintMapper mapper, SettingsFacade settings, PracticeCompanies practice, AuditRecorder audit, Clock clock) {
        this.notes = notes;
        this.creditNotes = creditNotes;
        this.prints = prints;
        this.goods = goods;
        this.rateLines = rateLines;
        this.staff = staff;
        this.mapper = mapper;
        this.settings = settings;
        this.practice = practice;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public CreditNotePrintViewResponse view(UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        SalesCreditNoteDetailResponse note = notes.load(id);
        requirePosted(note.status());
        CreditNotePrintRepository.Paper paper = prints.paper(tenantId, id).orElseThrow(SalesCreditNoteService::notFound);
        int last = prints.lastCopyNo(tenantId, id);
        return new CreditNotePrintViewResponse(note,
                new CreditNotePrintSupplierResponse(paper.getCompanyName(), paper.getTradeName(), paper.getGstin(),
                        blank(paper.getBranchAddress()) ? paper.getCompanyAddress() : paper.getBranchAddress(),
                        blank(paper.getBranchPhone()) ? paper.getCompanyPhone() : paper.getBranchPhone()),
                blank(paper.getCustomerAddress()) ? null : paper.getCustomerAddress(), lines(tenantId, note),
                settings.text("invoice.header_lines"), settings.text("invoice.terms"), practice.isPractice(tenantId),
                last, last + 1, copies(tenantId, prints.findByTenantIdAndCreditNoteIdOrderByCopyNoDesc(tenantId, id,
                        Limit.of(HISTORY_LIMIT))));
    }

    @Transactional
    public CreditNotePrintResultResponse print(UUID id, UUID idempotencyKey) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        SalesCreditNote note = creditNotes.findForUpdate(tenantId, id).orElseThrow(SalesCreditNoteService::notFound);
        requirePosted(note.getStatus().name());
        // After the lock, so two retries at the same moment can't both miss the first one's copy.
        CreditNotePrint done = idempotencyKey == null || userId == null ? null
                : prints.findByTenantIdAndPrintedByAndIdempotencyKey(tenantId, userId, idempotencyKey).orElse(null);
        if (done != null) {
            if (!done.getCreditNoteId().equals(id)) {
                throw new MarunthagamException(ErrorKind.CONFLICT, "COMMON_IDEMPOTENCY_KEY_REUSED",
                        "This request was already used for another credit note. Try again.");
            }
            return new CreditNotePrintResultResponse(copies(tenantId, List.of(done)).getFirst(),
                    prints.lastCopyNo(tenantId, id), true);
        }
        int copyNo = prints.lastCopyNo(tenantId, id) + 1;
        CreditNotePrint copy = prints.saveAndFlush(new CreditNotePrint(tenantId, id, copyNo, userId, idempotencyKey,
                clock.instant()));
        String no = note.getDocNo();
        audit.record(AuditEvent.of(AuditAction.PRINT, AuditEntity.SALES_CREDIT_NOTE, id,
                copyNo == 1 ? "Printed credit note " + no + " (original)"
                        : "Reprinted credit note " + no + " (duplicate copy " + copyNo + ")"));
        return new CreditNotePrintResultResponse(copies(tenantId, List.of(copy)).getFirst(), copyNo, false);
    }

    /** The goods that came back, or one line per GST rate on a rate-difference note. */
    private List<CreditNotePrintLineResponse> lines(UUID tenantId, SalesCreditNoteDetailResponse note) {
        return note.salesReturn() == null
                ? rateLines.findByTenantIdAndCreditNoteIdOrderByLineNo(tenantId, note.id()).stream()
                        .map(mapper::toLine).toList()
                : goods.findByTenantIdAndSalesReturnIdOrderByLineNo(tenantId, note.salesReturn().id()).stream()
                        .map(mapper::toLine).toList();
    }

    private List<CreditNotePrintCopyResponse> copies(UUID tenantId, List<CreditNotePrint> printed) {
        Map<UUID, String> names = staff.findByTenantIdAndIdIn(tenantId, printed.stream().map(CreditNotePrint::getPrintedBy)
                .filter(Objects::nonNull).distinct().toList()).stream()
                .collect(Collectors.toMap(ReturnStaff::getId, ReturnStaff::getFullName));
        return printed.stream().map(p -> mapper.toCopy(p, p.getPrintedBy() == null ? null : names.get(p.getPrintedBy())))
                .toList();
    }

    private static void requirePosted(String status) {
        if (!SalesCreditNoteStatus.POSTED.name().equals(status)) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "RETURNS_CREDIT_NOTE_NOT_POSTED",
                    "Only a posted credit note can be printed.");
        }
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
