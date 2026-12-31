package com.setupsworks.marunthagam.modules.returns.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.approval.api.ApprovalGate;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.returns.domain.SalesReturnRules;
import com.setupsworks.marunthagam.modules.returns.domain.SalesReturnRules.RestockState;
import com.setupsworks.marunthagam.modules.returns.repository.SalesReturnStore;
import com.setupsworks.marunthagam.modules.returns.repository.SalesReturnStore.InvoiceLine;
import com.setupsworks.marunthagam.modules.returns.repository.SalesReturnStore.InvoiceRef;
import com.setupsworks.marunthagam.modules.returns.repository.SalesReturnWriteStore;
import com.setupsworks.marunthagam.modules.returns.service.SalesReturnService.ReturnDetail;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchFiscalYear;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Writes and cancels draft sales returns (RET-01, POS-12). A draft is a record only: no inventory_movement, no credit
 * note, nothing is posted and no GST is recomputed (each line is a pro-rated snapshot of the sold line).
 *
 * <p>Rules set here, Prakalya to confirm: a return is made against one POSTED invoice of a branch the person works
 * at (this build never returns without an invoice, RET-09 is unconfirmed); the return belongs to the invoice's branch
 * and keeps its customer; one line per sold line; the quantity is above 0, 4 decimals, at most what is still
 * returnable (sold minus DRAFT and POSTED returns); taxable, each tax and the line total are the
 * sold line's amount x returned / sold, 4 decimals, HALF_UP (CALCULATIONS.md); the number comes from the branch's
 * {@code SR} series of the financial year that contains today; the return date is today; a line not marked is PENDING;
 * only a draft can be cancelled or changed. A change keeps the invoice, number, date and branch; an inspected line keeps
 * the pharmacist's mark while its quantity stays and is inspected again otherwise; a line on a replacement stays, with at
 * least what was replaced; another total withdraws the approval, which posting asks for again.
 */
@Service
public class SalesReturnDraftService {

    public static final String MANAGE = SalesReturnService.MANAGE;
    static final String DOC_TYPE = "SR";

    private final SalesReturnWriteStore writes;
    private final SalesReturnStore store;
    private final SalesReturnService reads;
    private final ReturnBranches branches;
    private final BranchFiscalYear years;
    private final NumberSeriesFacade numbers;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final ApprovalGate approvals;
    private final SalesReturnProperties properties;
    private final Clock clock;

    SalesReturnDraftService(SalesReturnWriteStore writes, SalesReturnStore store, SalesReturnService reads,
            ReturnBranches branches, BranchFiscalYear years, NumberSeriesFacade numbers,
            PermissionChecker permissions, AuditRecorder audit, SalesReturnProperties properties, Clock clock, ApprovalGate approvals) {
        this.approvals = approvals;
        this.writes = writes;
        this.store = store;
        this.reads = reads;
        this.branches = branches;
        this.years = years;
        this.numbers = numbers;
        this.permissions = permissions;
        this.audit = audit;
        this.properties = properties;
        this.clock = clock;
    }

    public record NewLine(UUID salesLineId, String qty, String restockState) {
    }

    public record NewReturn(UUID salesInvoiceId, String reasonCode, String notes, List<NewLine> lines) {
    }

    public record Created(ReturnDetail salesReturn, boolean replayed) {
    }

    private record Checked(UUID salesLineId, BigDecimal qty, RestockState restock) {
    }

    @Transactional
    public Created create(NewReturn cmd, UUID idempotencyKey) {
        return create(cmd, idempotencyKey, LocalDate.now(clock));
    }

    /** {@code today}: the day a return made offline was taken (POS-15). */
    @Transactional
    public Created create(NewReturn cmd, UUID idempotencyKey, LocalDate today) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        if (idempotencyKey != null) {
            UUID earlier = writes.idByIdempotencyKey(tenantId, idempotencyKey).orElse(null);
            if (earlier != null) {
                return replay(tenantId, earlier, cmd);
            }
        }
        if (cmd.salesInvoiceId() == null) {
            throw field(HttpStatus.BAD_REQUEST, "RETURNS_SALES_INVOICE_REQUIRED", "Choose the invoice to return.",
                    "salesInvoiceId");
        }
        String reason = reason(cmd.reasonCode());
        List<Checked> wanted = checkLines(cmd.lines());
        String notes = notes(cmd.notes());
        Set<UUID> usable = branches.usable(tenantId).stream().map(BranchSummary::id).collect(Collectors.toSet());
        InvoiceRef invoice = usable.isEmpty() ? null
                : store.invoice(tenantId, cmd.salesInvoiceId(), usable).orElse(null);
        if (invoice == null) {
            throw SalesReturnInvoiceService.invoiceNotFound();
        }
        // Locked before the returned quantities are read, so a second return of this invoice waits and then sees
        // this one (drafts reserve what they return).
        writes.lockInvoice(tenantId, invoice.id());
        Map<UUID, InvoiceLine> sold = store.invoiceLines(tenantId, invoice.id()).stream()
                .collect(Collectors.toMap(InvoiceLine::id, Function.identity()));
        List<SalesReturnWriteStore.NewLine> rows = onInvoice(wanted, sold);
        UUID fyId = years.on(invoice.branchId(), today).orElseThrow(() -> new MarunthagamException(
                HttpStatus.UNPROCESSABLE_ENTITY, "RETURNS_SALES_NO_FINANCIAL_YEAR",
                "There is no financial year for today's date. Ask the owner to set up the books.")).id();
        // A missing / inactive / used-up series is a 409 TENANCY_NUMBER_SERIES_* Problem with its own friendly text.
        String returnNo = numbers.next(invoice.branchId(), DOC_TYPE, fyId, null).number();
        UUID id;
        try {
            id = writes.insert(new SalesReturnWriteStore.NewReturn(tenantId, invoice.branchId(), fyId, returnNo, today,
                    invoice.id(), invoice.partyId(), invoice.customerName(), reason, notes,
                    sum(rows, SalesReturnWriteStore.NewLine::taxable), sum(rows, SalesReturnWriteStore.NewLine::cgst),
                    sum(rows, SalesReturnWriteStore.NewLine::sgst), sum(rows, SalesReturnWriteStore.NewLine::igst),
                    sum(rows, SalesReturnWriteStore.NewLine::lineTotal), idempotencyKey, userId, clock.instant()),
                    rows);
        } catch (DuplicateKeyException e) {
            // The same key arrived twice at the same moment: the unique index let one through, return that one.
            UUID earlier = idempotencyKey == null ? null
                    : writes.idByIdempotencyKey(tenantId, idempotencyKey).orElse(null);
            if (earlier == null) {
                throw e;
            }
            return replay(tenantId, earlier, cmd);
        }
        ReturnDetail created = reads.read(tenantId, id);
        // A return above the owner's value needs a second person (PLT-19). The request is made here so the approver sees it; the
        // document that acts on a return (posting) must check it with ApprovalGate.
        approvals.check("RETURN", id, returnNo, invoice.branchId(), sum(rows, SalesReturnWriteStore.NewLine::lineTotal),
                "Sales return " + returnNo + " against invoice " + invoice.docNo() + ", ₹" + sum(rows, SalesReturnWriteStore.NewLine::lineTotal).setScale(2, java.math.RoundingMode.HALF_UP).toPlainString(), userId);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.SALES_RETURN, id,
                "Draft sales return " + returnNo + " against invoice " + invoice.docNo()).after(snapshot(created)));
        return new Created(created, false);
    }

    /** Changes a draft: reason, notes and lines. The invoice stays: goods of another bill are another return. */
    @Transactional
    public ReturnDetail update(UUID id, String reasonCode, String notesText, List<NewLine> lines, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        if (!writes.lock(tenantId, id)) {
            throw SalesReturnService.notFound();
        }
        ReturnDetail before = reads.read(tenantId, id);
        Set<UUID> usable = branches.usable(tenantId).stream().map(BranchSummary::id).collect(Collectors.toSet());
        if (!usable.contains(before.branchId())) {
            throw SalesReturnService.notFound();
        }
        if (Versions.fromIfMatch(ifMatch) != before.version()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        if (!"DRAFT".equals(before.status()) || before.invoice() == null) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "RETURNS_SALES_NOT_EDITABLE",
                    "Only a draft return against an invoice can be changed.");
        }
        String reason = reason(reasonCode);
        List<Checked> wanted = checkLines(lines);
        String notes = notes(notesText);
        InvoiceRef invoice = store.invoice(tenantId, before.invoice().id(), usable)
                .orElseThrow(SalesReturnInvoiceService::invoiceNotFound);
        writes.lockInvoice(tenantId, invoice.id());
        Map<UUID, SalesReturnWriteStore.KeptLine> kept = writes.lockLines(tenantId, id).stream()
                .collect(Collectors.toMap(SalesReturnWriteStore.KeptLine::salesLineId, Function.identity()));
        // What this draft holds itself is free to be changed.
        Map<UUID, InvoiceLine> sold = store.invoiceLines(tenantId, invoice.id()).stream()
                .map(l -> kept.containsKey(l.id()) ? l.without(kept.get(l.id()).qty()) : l)
                .collect(Collectors.toMap(InvoiceLine::id, Function.identity()));
        List<SalesReturnWriteStore.NewLine> rows = new ArrayList<>();
        List<SalesReturnWriteStore.NewLine> checked = onInvoice(wanted, sold);
        for (int i = 0; i < checked.size(); i++) {
            var row = checked.get(i);
            var was = kept.get(row.salesLineId());
            if (was != null && row.qty().compareTo(was.replaced()) < 0) {
                throw replaced(row.itemName(), was.replaced(), "lines[" + i + "].qty");
            }
            // The inspection decides the stock, not this form; another quantity is looked at again.
            rows.add(was == null || !was.inspected() ? row
                    : row.withRestock(was.qty().compareTo(row.qty()) == 0 ? was.restockState() : RestockState.PENDING.name()));
        }
        Set<UUID> stays = rows.stream().map(SalesReturnWriteStore.NewLine::salesLineId).collect(Collectors.toSet());
        kept.values().stream().filter(k -> k.onReplacement() && !stays.contains(k.salesLineId())).findFirst().ifPresent(k -> {
            throw replaced(sold.get(k.salesLineId()).itemName(), k.replaced(), "lines");
        });
        BigDecimal total = sum(rows, SalesReturnWriteStore.NewLine::lineTotal);
        writes.update(new SalesReturnWriteStore.NewReturn(tenantId, before.branchId(), before.fyId(), before.returnNo(),
                before.returnDate(), invoice.id(), before.partyId(), before.customerName(), reason, notes,
                sum(rows, SalesReturnWriteStore.NewLine::taxable), sum(rows, SalesReturnWriteStore.NewLine::cgst),
                sum(rows, SalesReturnWriteStore.NewLine::sgst), sum(rows, SalesReturnWriteStore.NewLine::igst), total, null,
                userId, clock.instant()), id, rows, kept);
        if (total.compareTo(new BigDecimal(before.net())) != 0) {
            approvals.withdraw("RETURN", id, userId);
        }
        ReturnDetail after = reads.read(tenantId, id);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SALES_RETURN, id,
                "Changed draft sales return " + after.returnNo()).before(snapshot(before)).after(snapshot(after)));
        return after;
    }

    private static MarunthagamException replaced(String item, BigDecimal qty, String path) {
        return field(HttpStatus.CONFLICT, "RETURNS_SALES_LINE_REPLACED", item + " is on a replacement"
                + (qty.signum() > 0 ? " for " + qty.stripTrailingZeros().toPlainString() : "")
                + ", so it stays on this return.", path);
    }

    @Transactional
    public ReturnDetail cancel(UUID id, String reasonText, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        if (!writes.lock(tenantId, id)) {
            throw SalesReturnService.notFound();
        }
        ReturnDetail before = reads.read(tenantId, id);
        if (Versions.fromIfMatch(ifMatch) != before.version()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        if (!"DRAFT".equals(before.status())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "RETURNS_SALES_NOT_CANCELLABLE",
                    "Only a draft return can be cancelled.");
        }
        String reason = SalesReturnRules.clean(reasonText);
        if (reason == null || reason.length() > SalesReturnRules.CANCEL_REASON_MAX) {
            throw field(HttpStatus.BAD_REQUEST, "RETURNS_SALES_CANCEL_REASON_INVALID",
                    "Say why, in up to " + SalesReturnRules.CANCEL_REASON_MAX + " characters.", "reason");
        }
        writes.cancel(tenantId, id, reason, TenantContext.userId().orElse(null), clock.instant());
        ReturnDetail after = reads.read(tenantId, id);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SALES_RETURN, id,
                "Cancelled draft sales return " + after.returnNo()).before(snapshot(before)).after(snapshot(after)));
        return after;
    }

    private Created replay(UUID tenantId, UUID earlierId, NewReturn cmd) {
        ReturnDetail earlier = reads.read(tenantId, earlierId);
        if (earlier.invoice() == null || !earlier.invoice().id().equals(cmd.salesInvoiceId()) || cmd.lines() == null
                || earlier.lines().size() != cmd.lines().size()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "COMMON_IDEMPOTENCY_MISMATCH",
                    "This request was already used for a different sales return.");
        }
        return new Created(earlier, true);
    }

    private String reason(String text) {
        String wanted = text == null ? "" : text.trim();
        return store.reasons().stream().map(SalesReturnStore.Reason::code).filter(c -> c.equalsIgnoreCase(wanted))
                .findFirst().orElseThrow(() -> field(HttpStatus.BAD_REQUEST, "RETURNS_SALES_REASON_INVALID",
                        "Choose a reason from the list.", "reasonCode"));
    }

    private List<Checked> checkLines(List<NewLine> lines) {
        if (lines == null || lines.isEmpty()) {
            throw field(HttpStatus.BAD_REQUEST, "RETURNS_SALES_LINES_REQUIRED",
                    "Add at least one line to the return.", "lines");
        }
        if (lines.size() > properties.maxLines()) {
            throw field(HttpStatus.BAD_REQUEST, "RETURNS_SALES_TOO_MANY_LINES", "A return can have at most "
                    + properties.maxLines() + " lines. Split it into two returns.", "lines");
        }
        Set<UUID> seen = new HashSet<>();
        List<Checked> out = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            NewLine l = lines.get(i);
            String path = "lines[" + i + "]";
            if (l == null || l.salesLineId() == null) {
                throw field(HttpStatus.BAD_REQUEST, "RETURNS_SALES_LINE_REQUIRED", "Choose the invoice line.",
                        path + ".salesLineId");
            }
            if (!seen.add(l.salesLineId())) {
                throw field(HttpStatus.UNPROCESSABLE_ENTITY, "RETURNS_SALES_DUPLICATE_LINE",
                        "This invoice line is already on the return. Change its quantity instead.",
                        path + ".salesLineId");
            }
            RestockState restock = SalesReturnRules.restockState(l.restockState()).orElseThrow(
                    () -> field(HttpStatus.BAD_REQUEST, "RETURNS_SALES_RESTOCK_STATE_INVALID",
                            "Choose saleable, not saleable or decide later.", path + ".restockState"));
            out.add(new Checked(l.salesLineId(), SalesReturnRules.qty(l.qty(), path + ".qty"), restock));
        }
        return out;
    }

    private static String notes(String text) {
        String t = SalesReturnRules.clean(text);
        if (t != null && t.length() > SalesReturnRules.NOTES_MAX) {
            throw field(HttpStatus.BAD_REQUEST, "RETURNS_SALES_NOTES_INVALID",
                    "Notes can be up to " + SalesReturnRules.NOTES_MAX + " characters.", "notes");
        }
        return t;
    }

    /** Each requested line against the sold line: it must be on the invoice and the quantity still returnable. */
    private static List<SalesReturnWriteStore.NewLine> onInvoice(List<Checked> wanted, Map<UUID, InvoiceLine> sold) {
        List<SalesReturnWriteStore.NewLine> out = new ArrayList<>();
        for (int i = 0; i < wanted.size(); i++) {
            Checked w = wanted.get(i);
            String path = "lines[" + i + "]";
            InvoiceLine s = sold.get(w.salesLineId());
            if (s == null) {
                throw field(HttpStatus.NOT_FOUND, "RETURNS_SALES_LINE_NOT_ON_INVOICE",
                        "This line is not on the invoice.", path + ".salesLineId");
            }
            BigDecimal returnable = SalesReturnRules.returnable(s.qty(), s.returnedQty());
            if (w.qty().compareTo(returnable) > 0) {
                throw field(HttpStatus.UNPROCESSABLE_ENTITY, "RETURNS_QTY_EXCEEDS_SOLD",
                        s.itemName() + ": only " + returnable.stripTrailingZeros().toPlainString()
                                + " can still be returned (sold " + s.qty().stripTrailingZeros().toPlainString()
                                + ", already returned " + s.returnedQty().stripTrailingZeros().toPlainString() + ").",
                        path + ".qty");
            }
            out.add(new SalesReturnWriteStore.NewLine(s.id(), s.itemId(), s.itemName(), s.batchId(), s.batchNo(),
                    w.qty(), s.rate(), s.gstRate(), SalesReturnRules.prorate(s.taxable(), w.qty(), s.qty()),
                    SalesReturnRules.prorate(s.cgst(), w.qty(), s.qty()),
                    SalesReturnRules.prorate(s.sgst(), w.qty(), s.qty()),
                    SalesReturnRules.prorate(s.igst(), w.qty(), s.qty()),
                    SalesReturnRules.prorate(s.lineTotal(), w.qty(), s.qty()), w.restock().name()));
        }
        return out;
    }

    private static BigDecimal sum(List<SalesReturnWriteStore.NewLine> rows,
            Function<SalesReturnWriteStore.NewLine, BigDecimal> part) {
        return rows.stream().map(part).reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(SalesReturnRules.SCALE, java.math.RoundingMode.HALF_UP);
    }

    private static MarunthagamException field(HttpStatus status, String code, String message, String path) {
        return new MarunthagamException(status, code, message).setProperty("field", path);
    }

    private static Map<String, Object> snapshot(ReturnDetail r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("returnNo", r.returnNo());
        m.put("status", r.status());
        m.put("invoice", r.invoice() == null ? null : r.invoice().docNo());
        m.put("customer", r.customerName());
        m.put("reason", r.reasonCode());
        m.put("total", r.net());
        m.put("lines", r.lines().stream()
                .map(l -> l.itemName() + " x " + l.qty() + " @ " + l.rate() + " (" + l.restockState() + ")").toList());
        if (r.cancelReason() != null) {
            m.put("cancelReason", r.cancelReason());
        }
        return m;
    }
}
