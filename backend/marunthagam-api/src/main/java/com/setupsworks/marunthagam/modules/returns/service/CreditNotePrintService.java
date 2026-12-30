package com.setupsworks.marunthagam.modules.returns.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.returns.domain.SalesCreditNoteStatus;
import com.setupsworks.marunthagam.modules.returns.repository.CreditNotePrintStore;
import com.setupsworks.marunthagam.modules.returns.repository.CreditNotePrintStore.PrintRow;
import com.setupsworks.marunthagam.modules.returns.service.SalesCreditNoteService.NoteDetail;
import com.setupsworks.marunthagam.modules.tenancy.api.PracticeCompanies;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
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

    @Schema(name = "CreditNotePrintCopy")
    public record Copy(int copyNo, boolean duplicate, UUID printedBy, String printedByName, Instant printedAt) {}

    @Schema(name = "CreditNotePrintSupplier")
    public record Supplier(String companyName, String tradeName, String gstin, String address, String phone) {}

    /** {@code itemName}, {@code qty} and {@code rate} are null on a rate-difference note (one line per GST rate). */
    @Schema(name = "CreditNotePrintLine")
    public record Line(int lineNo, String itemName, String batchNo, String qty, String rate, String gstRate,
            String taxable, String cgst, String sgst, String igst, String total) {}

    @Schema(name = "CreditNotePrintView")
    public record View(NoteDetail note, Supplier supplier, String customerAddress, List<Line> lines, String headerLines,
            String terms, boolean practice, int printCount, int nextCopyNo, List<Copy> history) {}

    @Schema(name = "CreditNotePrintResult")
    public record Result(Copy copy, int printCount, boolean replayed) {}

    private final SalesCreditNoteService notes;
    private final CreditNotePrintStore store;
    private final PermissionChecker permissions;
    private final SettingsFacade settings;
    private final PracticeCompanies practice;
    private final AuditRecorder audit;
    private final Clock clock;

    CreditNotePrintService(SalesCreditNoteService notes, CreditNotePrintStore store, PermissionChecker permissions,
            SettingsFacade settings, PracticeCompanies practice, AuditRecorder audit, Clock clock) {
        this.notes = notes;
        this.store = store;
        this.permissions = permissions;
        this.settings = settings;
        this.practice = practice;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public View view(UUID id) {
        permissions.require(PRINT);
        UUID tenantId = TenantContext.requireTenantId();
        NoteDetail note = notes.load(id);
        requirePosted(note.status());
        CreditNotePrintStore.Paper p = store.paper(tenantId, id).orElseThrow(SalesCreditNoteService::notFound);
        int last = store.lastCopyNo(tenantId, id);
        return new View(note,
                new Supplier(p.companyName(), p.tradeName(), p.gstin(),
                        blank(p.branchAddress()) ? p.companyAddress() : p.branchAddress(),
                        blank(p.branchPhone()) ? p.companyPhone() : p.branchPhone()),
                blank(p.customerAddress()) ? null : p.customerAddress(),
                store.lines(tenantId, id).stream().map(CreditNotePrintService::line).toList(),
                settings.text("invoice.header_lines"), settings.text("invoice.terms"), practice.isPractice(tenantId),
                last, last + 1,
                store.history(tenantId, id, HISTORY_LIMIT).stream().map(CreditNotePrintService::copy).toList());
    }

    @Transactional
    public Result print(UUID id, UUID idempotencyKey) {
        permissions.require(PRINT);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        requirePosted(store.lockStatus(tenantId, id).orElseThrow(SalesCreditNoteService::notFound));
        // After the lock, so two retries at the same moment can't both miss the first one's copy.
        Optional<PrintRow> done = idempotencyKey == null || userId == null ? Optional.empty()
                : store.findByKey(tenantId, userId, idempotencyKey);
        if (done.isPresent()) {
            if (!done.get().creditNoteId().equals(id)) {
                throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_IDEMPOTENCY_KEY_REUSED",
                        "This request was already used for another credit note. Try again.");
            }
            return new Result(copy(done.get()), store.lastCopyNo(tenantId, id), true);
        }
        int copyNo = store.lastCopyNo(tenantId, id) + 1;
        store.insert(tenantId, Uuids.v7(), id, copyNo, userId, idempotencyKey, clock.instant());
        String no = notes.load(id).creditNoteNo();
        audit.record(AuditEvent.of(AuditAction.PRINT, AuditEntity.SALES_CREDIT_NOTE, id,
                copyNo == 1 ? "Printed credit note " + no + " (original)"
                        : "Reprinted credit note " + no + " (duplicate copy " + copyNo + ")"));
        return new Result(copy(store.history(tenantId, id, 1).getFirst()), copyNo, false);
    }

    private static void requirePosted(String status) {
        if (!SalesCreditNoteStatus.POSTED.name().equals(status)) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "RETURNS_CREDIT_NOTE_NOT_POSTED",
                    "Only a posted credit note can be printed.");
        }
    }

    private static Copy copy(PrintRow r) {
        return new Copy(r.copyNo(), r.copyNo() > 1, r.printedBy(), r.printedByName(), r.printedAt());
    }

    private static Line line(CreditNotePrintStore.Line l) {
        return new Line(l.lineNo(), l.itemName(), l.batchNo(), text(l.qty()), text(l.rate()), text(l.gstRate()),
                text(l.taxable()), text(l.cgst()), text(l.sgst()), text(l.igst()), text(l.total()));
    }

    private static String text(BigDecimal v) {
        return v == null ? null : v.setScale(SalesCreditNoteService.MONEY_SCALE, RoundingMode.HALF_UP).toPlainString();
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
