package com.setupsworks.marunthagam.modules.returns.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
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

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.approval.api.ApprovalGate;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.returns.domain.NoteTotals;
import com.setupsworks.marunthagam.modules.returns.domain.ReturnableLine;
import com.setupsworks.marunthagam.modules.returns.domain.SalesReturn;
import com.setupsworks.marunthagam.modules.returns.domain.SalesReturnLine;
import com.setupsworks.marunthagam.modules.returns.domain.SalesReturnLine.Content;
import com.setupsworks.marunthagam.modules.returns.domain.SalesReturnRules;
import com.setupsworks.marunthagam.modules.returns.domain.SalesReturnRules.RestockState;
import com.setupsworks.marunthagam.modules.returns.domain.SalesReturnStatus;
import com.setupsworks.marunthagam.modules.returns.domain.SoldBill;
import com.setupsworks.marunthagam.modules.returns.domain.SoldLine;
import com.setupsworks.marunthagam.modules.returns.dto.request.SalesReturnCancelRequest;
import com.setupsworks.marunthagam.modules.returns.dto.request.SalesReturnCreateRequest;
import com.setupsworks.marunthagam.modules.returns.dto.request.SalesReturnLineRequest;
import com.setupsworks.marunthagam.modules.returns.dto.request.SalesReturnUpdateRequest;
import com.setupsworks.marunthagam.modules.returns.dto.response.SalesReturnDetailResponse;
import com.setupsworks.marunthagam.modules.returns.mapper.AmountText;
import com.setupsworks.marunthagam.modules.returns.repository.ReturnPlaceRepository;
import com.setupsworks.marunthagam.modules.returns.repository.SalesReturnLineRepository;
import com.setupsworks.marunthagam.modules.returns.repository.SalesReturnRepository;
import com.setupsworks.marunthagam.modules.returns.repository.SoldBillRepository;
import com.setupsworks.marunthagam.modules.returns.repository.SoldLineRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchFiscalYear;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.security.TenantContext;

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

    static final String DOC_TYPE = "SR";

    private final SalesReturnRepository returns;
    private final SalesReturnLineRepository returnLines;
    private final SoldBillRepository bills;
    private final SoldLineRepository soldLines;
    private final ReturnPlaceRepository places;
    private final SalesReturnService reads;
    private final LookupLists lookups;
    private final ReturnBranches branches;
    private final BranchFiscalYear years;
    private final NumberSeriesFacade numbers;
    private final AuditRecorder audit;
    private final SalesReturnProperties properties;
    private final Clock clock;
    private final ApprovalGate approvals;

    SalesReturnDraftService(SalesReturnRepository returns, SalesReturnLineRepository returnLines,
            SoldBillRepository bills, SoldLineRepository soldLines, ReturnPlaceRepository places,
            SalesReturnService reads, LookupLists lookups, ReturnBranches branches, BranchFiscalYear years,
            NumberSeriesFacade numbers, AuditRecorder audit, SalesReturnProperties properties, Clock clock,
            ApprovalGate approvals) {
        this.returns = returns;
        this.returnLines = returnLines;
        this.bills = bills;
        this.soldLines = soldLines;
        this.places = places;
        this.reads = reads;
        this.lookups = lookups;
        this.branches = branches;
        this.years = years;
        this.numbers = numbers;
        this.audit = audit;
        this.properties = properties;
        this.clock = clock;
        this.approvals = approvals;
    }

    public record Created(SalesReturnDetailResponse salesReturn, boolean replayed) {
    }

    private record Checked(UUID salesLineId, BigDecimal qty, RestockState restock) {
    }

    @Transactional
    public Created create(SalesReturnCreateRequest cmd, UUID idempotencyKey) {
        return create(cmd, idempotencyKey, LocalDate.now(clock));
    }

    /** {@code today}: the day a return made offline was taken (POS-15). */
    @Transactional
    public Created create(SalesReturnCreateRequest cmd, UUID idempotencyKey, LocalDate today) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        if (idempotencyKey != null) {
            returns.lock(lockKey(tenantId, idempotencyKey));
            SalesReturn earlier = returns.findByTenantIdAndIdempotencyKey(tenantId, idempotencyKey).orElse(null);
            if (earlier != null) {
                return replay(earlier, cmd);
            }
        }
        if (cmd.salesInvoiceId() == null) {
            throw field(ErrorKind.INVALID, "RETURNS_SALES_INVOICE_REQUIRED", "Choose the invoice to return.",
                    "salesInvoiceId");
        }
        String reason = reason(cmd.reasonCode());
        List<Checked> wanted = checkLines(cmd.lines());
        String notes = notes(cmd.notes());
        Set<UUID> usable = usable(tenantId);
        SoldBill bill = usable.isEmpty() ? null
                : bills.findPosted(tenantId, usable, cmd.salesInvoiceId()).orElse(null);
        if (bill == null) {
            throw SalesReturnInvoiceService.invoiceNotFound();
        }
        // Locked before the returned quantities are read, so a second return of this invoice waits and then sees
        // this one (drafts reserve what they return).
        bills.lock(tenantId, bill.getId());
        Map<UUID, ReturnableLine> sold = soldLines.returnable(tenantId, bill.getId()).stream()
                .collect(Collectors.toMap(l -> l.sold().getId(), Function.identity()));
        List<Content> rows = onInvoice(wanted, sold);
        UUID branchId = bill.getBranchId();
        UUID fyId = years.on(branchId, today).orElseThrow(() -> new MarunthagamException(
                ErrorKind.RULE_VIOLATION, "RETURNS_SALES_NO_FINANCIAL_YEAR",
                "There is no financial year for today's date. Ask the owner to set up the books.")).id();
        // A missing / inactive / used-up series is a 409 TENANCY_NUMBER_SERIES_* Problem with its own friendly text.
        String returnNo = numbers.next(branchId, DOC_TYPE, fyId, null).number();
        NoteTotals totals = totals(rows);
        Instant now = clock.instant();
        SalesReturn draft = new SalesReturn(tenantId, new SalesReturn.Header(places.getReferenceById(branchId), fyId,
                returnNo, today, bill, bill.getParty(), bill.getPartyName()), reason, notes, totals, idempotencyKey,
                userId, now);
        saveNew(returns, returnLines, draft, rows, userId, now);
        SalesReturnDetailResponse created = reads.detail(draft);
        // A return above the owner's value needs a second person (PLT-19). The request is made here so the approver sees it; the
        // document that acts on a return (posting) must check it with ApprovalGate.
        approvals.check(ReturnPostingChecks.APPROVAL_TYPE, draft.getId(), returnNo, branchId, totals.getGrand(),
                "Sales return " + returnNo + " against invoice " + bill.getDocNo() + ", ₹"
                        + AmountText.rupees(totals.getGrand()), userId);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.SALES_RETURN, draft.getId(),
                "Draft sales return " + returnNo + " against invoice " + bill.getDocNo()).after(snapshot(created)));
        return new Created(created, false);
    }

    /** One transaction at a time makes a return under a key, with or without the bill. */
    static String lockKey(UUID tenantId, UUID idempotencyKey) {
        return "sales-return:" + tenantId + ":" + idempotencyKey;
    }

    static void saveNew(SalesReturnRepository returns, SalesReturnLineRepository lines, SalesReturn draft,
            List<Content> rows, UUID userId, Instant now) {
        returns.save(draft);
        for (int i = 0; i < rows.size(); i++) {
            lines.save(new SalesReturnLine(draft, i + 1, rows.get(i), userId, now));
        }
        lines.flush();
    }

    /** Changes a draft: reason, notes and lines. The invoice stays: goods of another bill are another return. */
    @Transactional
    public SalesReturnDetailResponse update(UUID id, SalesReturnUpdateRequest cmd, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        SalesReturn draft = returns.findForUpdate(tenantId, id).orElseThrow(SalesReturnService::notFound);
        // Held and read before anything else reads them: none is inspected or replaced while the return is changed.
        List<SalesReturnLine> held = returnLines.findAllForUpdate(tenantId, id);
        Set<UUID> usable = usable(tenantId);
        if (!usable.contains(draft.getPlace().getId())) {
            throw SalesReturnService.notFound();
        }
        requireVersion(draft, version);
        if (draft.getStatus() != SalesReturnStatus.DRAFT || draft.getBill() == null) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "RETURNS_SALES_NOT_EDITABLE",
                    "Only a draft return against an invoice can be changed.");
        }
        SalesReturnDetailResponse before = reads.detail(draft);
        String reason = reason(cmd.reasonCode());
        List<Checked> wanted = checkLines(cmd.lines());
        String notes = notes(cmd.notes());
        SoldBill bill = bills.findPosted(tenantId, usable, draft.getBill().getId())
                .orElseThrow(SalesReturnInvoiceService::invoiceNotFound);
        bills.lock(tenantId, bill.getId());
        Map<UUID, SalesReturnLine> kept = held.stream()
                .collect(Collectors.toMap(SalesReturnLine::getSalesLineId, Function.identity()));
        Map<UUID, BigDecimal> replaced = returnLines.replaced(tenantId, id).stream()
                .collect(Collectors.toMap(SalesReturnLineRepository.Replaced::getLineId,
                        SalesReturnLineRepository.Replaced::getQty));
        // What this draft holds itself is free to be changed.
        Map<UUID, ReturnableLine> sold = soldLines.returnable(tenantId, bill.getId()).stream()
                .map(l -> kept.containsKey(l.sold().getId()) ? l.without(kept.get(l.sold().getId()).getQty()) : l)
                .collect(Collectors.toMap(l -> l.sold().getId(), Function.identity()));
        List<Content> rows = keepInspections(onInvoice(wanted, sold), kept, replaced);
        Set<UUID> stays = rows.stream().map(Content::salesLineId).collect(Collectors.toSet());
        kept.values().stream().filter(k -> replaced.containsKey(k.getId()) && !stays.contains(k.getSalesLineId()))
                .findFirst().ifPresent(k -> {
                    throw replaced(k.getItemName(), replaced.get(k.getId()), "lines");
                });
        NoteTotals totals = totals(rows);
        boolean sameTotal = totals.getGrand().compareTo(draft.getTotals().getGrand()) == 0;
        Instant now = clock.instant();
        draft.change(reason, notes, totals, userId, now);
        write(draft, rows, kept, userId, now);
        if (!sameTotal) {
            approvals.withdraw(ReturnPostingChecks.APPROVAL_TYPE, id, userId);
        }
        SalesReturnDetailResponse after = reads.detail(draft);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SALES_RETURN, id,
                "Changed draft sales return " + after.returnNo()).before(snapshot(before)).after(snapshot(after)));
        return after;
    }

    /** The inspection decides the stock, not this form; another quantity is looked at again. */
    private static List<Content> keepInspections(List<Content> rows, Map<UUID, SalesReturnLine> kept,
            Map<UUID, BigDecimal> replaced) {
        List<Content> out = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            Content row = rows.get(i);
            SalesReturnLine was = kept.get(row.salesLineId());
            if (was != null && row.qty().compareTo(replaced.getOrDefault(was.getId(), BigDecimal.ZERO)) < 0) {
                throw replaced(row.itemName(), replaced.get(was.getId()), "lines[" + i + "].qty");
            }
            out.add(was == null || was.getInspectionResult() == null ? row
                    : row.withRestock(was.getQty().compareTo(row.qty()) == 0 ? was.getRestockState()
                            : RestockState.PENDING));
        }
        return out;
    }

    /** Lines that stay keep their id; {@code kept} maps a sold line to the line on the draft. */
    private void write(SalesReturn draft, List<Content> rows, Map<UUID, SalesReturnLine> kept, UUID userId, Instant now) {
        Set<UUID> stays = rows.stream().map(Content::salesLineId).collect(Collectors.toSet());
        kept.values().stream().filter(l -> !stays.contains(l.getSalesLineId())).forEach(returnLines::delete);
        returnLines.flush();
        returnLines.stepAside(draft.getTenantId(), draft.getId());
        for (int i = 0; i < rows.size(); i++) {
            SalesReturnLine line = kept.get(rows.get(i).salesLineId());
            if (line == null) {
                returnLines.save(new SalesReturnLine(draft, i + 1, rows.get(i), userId, now));
            } else {
                line.change(i + 1, rows.get(i), userId, now);
            }
        }
        returnLines.flush();
    }

    private Set<UUID> usable(UUID tenantId) {
        return branches.usable(tenantId).stream().map(BranchSummary::id).collect(Collectors.toSet());
    }

    private static void requireVersion(SalesReturn draft, long version) {
        if (version != draft.getVersion()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
    }

    private static MarunthagamException replaced(String item, BigDecimal qty, String path) {
        return field(ErrorKind.CONFLICT, "RETURNS_SALES_LINE_REPLACED", item + " is on a replacement"
                + (qty.signum() > 0 ? " for " + qty.stripTrailingZeros().toPlainString() : "")
                + ", so it stays on this return.", path);
    }

    @Transactional
    public SalesReturnDetailResponse cancel(UUID id, SalesReturnCancelRequest cmd, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        SalesReturn draft = returns.findForUpdate(tenantId, id).orElseThrow(SalesReturnService::notFound);
        requireVersion(draft, version);
        if (draft.getStatus() != SalesReturnStatus.DRAFT) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "RETURNS_SALES_NOT_CANCELLABLE",
                    "Only a draft return can be cancelled.");
        }
        String reason = SalesReturnRules.clean(cmd.reason());
        if (reason == null || reason.length() > SalesReturnRules.CANCEL_REASON_MAX) {
            throw field(ErrorKind.INVALID, "RETURNS_SALES_CANCEL_REASON_INVALID",
                    "Say why, in up to " + SalesReturnRules.CANCEL_REASON_MAX + " characters.", "reason");
        }
        SalesReturnDetailResponse before = reads.detail(draft);
        draft.cancel(reason, TenantContext.userId().orElse(null), clock.instant());
        returns.flush();
        SalesReturnDetailResponse after = reads.detail(draft);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SALES_RETURN, id,
                "Cancelled draft sales return " + after.returnNo()).before(snapshot(before)).after(snapshot(after)));
        return after;
    }

    private Created replay(SalesReturn first, SalesReturnCreateRequest cmd) {
        SalesReturnDetailResponse earlier = reads.detail(first);
        if (earlier.invoice() == null || !earlier.invoice().id().equals(cmd.salesInvoiceId()) || cmd.lines() == null
                || earlier.lines().size() != cmd.lines().size()) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "COMMON_IDEMPOTENCY_MISMATCH",
                    "This request was already used for a different sales return.");
        }
        return new Created(earlier, true);
    }

    private String reason(String text) {
        String wanted = text == null ? "" : text.trim();
        return lookups.options(SalesReturnService.REASONS).stream().map(LookupLists.LookupItem::code).filter(c -> c.equalsIgnoreCase(wanted))
                .findFirst().orElseThrow(() -> field(ErrorKind.INVALID, "RETURNS_SALES_REASON_INVALID",
                        "Choose a reason from the list.", "reasonCode"));
    }

    private List<Checked> checkLines(List<SalesReturnLineRequest> lines) {
        if (lines == null || lines.isEmpty()) {
            throw field(ErrorKind.INVALID, "RETURNS_SALES_LINES_REQUIRED",
                    "Add at least one line to the return.", "lines");
        }
        if (lines.size() > properties.maxLines()) {
            throw field(ErrorKind.INVALID, "RETURNS_SALES_TOO_MANY_LINES", "A return can have at most "
                    + properties.maxLines() + " lines. Split it into two returns.", "lines");
        }
        Set<UUID> seen = new HashSet<>();
        List<Checked> out = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            SalesReturnLineRequest l = lines.get(i);
            String path = "lines[" + i + "]";
            if (l == null || l.salesLineId() == null) {
                throw field(ErrorKind.INVALID, "RETURNS_SALES_LINE_REQUIRED", "Choose the invoice line.",
                        path + ".salesLineId");
            }
            if (!seen.add(l.salesLineId())) {
                throw field(ErrorKind.RULE_VIOLATION, "RETURNS_SALES_DUPLICATE_LINE",
                        "This invoice line is already on the return. Change its quantity instead.",
                        path + ".salesLineId");
            }
            RestockState restock = SalesReturnRules.restockState(l.restockState()).orElseThrow(
                    () -> field(ErrorKind.INVALID, "RETURNS_SALES_RESTOCK_STATE_INVALID",
                            "Choose saleable, not saleable or decide later.", path + ".restockState"));
            out.add(new Checked(l.salesLineId(), SalesReturnRules.qty(l.qty(), path + ".qty"), restock));
        }
        return out;
    }

    private static String notes(String text) {
        String t = SalesReturnRules.clean(text);
        if (t != null && t.length() > SalesReturnRules.NOTES_MAX) {
            throw field(ErrorKind.INVALID, "RETURNS_SALES_NOTES_INVALID",
                    "Notes can be up to " + SalesReturnRules.NOTES_MAX + " characters.", "notes");
        }
        return t;
    }

    /** Each requested line against the sold line: it must be on the invoice and the quantity still returnable. */
    private static List<Content> onInvoice(List<Checked> wanted, Map<UUID, ReturnableLine> sold) {
        List<Content> out = new ArrayList<>();
        for (int i = 0; i < wanted.size(); i++) {
            Checked w = wanted.get(i);
            String path = "lines[" + i + "]";
            ReturnableLine line = sold.get(w.salesLineId());
            if (line == null) {
                throw field(ErrorKind.NOT_FOUND, "RETURNS_SALES_LINE_NOT_ON_INVOICE",
                        "This line is not on the invoice.", path + ".salesLineId");
            }
            SoldLine s = line.sold();
            if (w.qty().compareTo(line.getReturnableQty()) > 0) {
                throw field(ErrorKind.RULE_VIOLATION, "RETURNS_QTY_EXCEEDS_SOLD",
                        s.getItemName() + ": only " + AmountText.plain(line.getReturnableQty())
                                + " can still be returned (sold " + AmountText.plain(s.getQty()) + ", already returned "
                                + AmountText.plain(line.returnedQty()) + ").", path + ".qty");
            }
            out.add(new Content(s.getId(), s.getItemId(), s.getItemName(), s.getBatch(), s.getBatchNo(), w.qty(),
                    s.getRate(), s.getGstRate(), SalesReturnRules.prorate(s.getTaxable(), w.qty(), s.getQty()),
                    SalesReturnRules.prorate(s.getCgst(), w.qty(), s.getQty()),
                    SalesReturnRules.prorate(s.getSgst(), w.qty(), s.getQty()),
                    SalesReturnRules.prorate(s.getIgst(), w.qty(), s.getQty()),
                    SalesReturnRules.prorate(s.getLineTotal(), w.qty(), s.getQty()), w.restock()));
        }
        return out;
    }

    /** The cess and the round-off are worked out when the return is posted. */
    static NoteTotals totals(List<Content> rows) {
        return new NoteTotals(sum(rows, Content::taxable), sum(rows, Content::cgst), sum(rows, Content::sgst),
                sum(rows, Content::igst), BigDecimal.ZERO, BigDecimal.ZERO, sum(rows, Content::lineTotal));
    }

    private static BigDecimal sum(List<Content> rows, Function<Content, BigDecimal> part) {
        return rows.stream().map(part).reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(SalesReturnRules.SCALE, RoundingMode.HALF_UP);
    }

    private static MarunthagamException field(ErrorKind status, String code, String message, String path) {
        return new MarunthagamException(status, code, message).setProperty("field", path);
    }

    private static Map<String, Object> snapshot(SalesReturnDetailResponse r) {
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
