package com.setupsworks.meno.modules.returns.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.setupsworks.meno.common.error.MenoException;
import com.setupsworks.meno.common.persistence.Uuids;
import com.setupsworks.meno.common.web.Versions;
import com.setupsworks.meno.modules.approval.api.ApprovalGate;
import com.setupsworks.meno.modules.audit.api.AuditAction;
import com.setupsworks.meno.modules.audit.api.AuditEntity;
import com.setupsworks.meno.modules.audit.api.AuditEvent;
import com.setupsworks.meno.modules.audit.api.AuditRecorder;
import com.setupsworks.meno.modules.inventory.api.ReturnStock;
import com.setupsworks.meno.modules.returns.api.ReturnNoteEvents;
import com.setupsworks.meno.modules.returns.domain.ReturnPostingRules;
import com.setupsworks.meno.modules.returns.domain.SalesReturnRules;
import com.setupsworks.meno.modules.returns.repository.RateNoteStore;
import com.setupsworks.meno.modules.returns.repository.ReturnPostingStore;
import com.setupsworks.meno.modules.returns.repository.SalesReturnWriteStore;
import com.setupsworks.meno.modules.returns.service.SalesReturnService.ReturnDetail;
import com.setupsworks.meno.modules.tenancy.api.BranchFiscalYear;
import com.setupsworks.meno.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.meno.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.meno.security.PermissionChecker;
import com.setupsworks.meno.security.TenantContext;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Posts a draft sales return (RET-01, RET-02) in one transaction: saleable goods go back into their batches, the
 * credit note is raised, and accounts and GST pick it up. The amounts are the returned part of what the invoice
 * line charged. A posted return is never edited.
 */
@Service
public class SalesReturnPostingService {

    static final String DOC_TYPE = "CN";
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    private final ReturnPostingStore store;
    private final SalesReturnWriteStore writes;
    private final RateNoteStore settlements;
    private final SalesReturnService reads;
    private final ReturnBranches branches;
    private final BranchFiscalYear years;
    private final NumberSeriesFacade numbers;
    private final PermissionChecker permissions;
    private final ReturnStock stock;
    private final ApprovalGate approvals;
    private final AuditRecorder audit;
    private final ApplicationEventPublisher events;
    private final ReturnPostingProperties properties;
    private final Clock clock;

    SalesReturnPostingService(ReturnPostingStore store, SalesReturnWriteStore writes, RateNoteStore settlements,
            SalesReturnService reads, ReturnBranches branches, BranchFiscalYear years, NumberSeriesFacade numbers,
            PermissionChecker permissions, ReturnStock stock, ApprovalGate approvals, AuditRecorder audit,
            ApplicationEventPublisher events, ReturnPostingProperties properties, Clock clock) {
        this.store = store;
        this.writes = writes;
        this.settlements = settlements;
        this.reads = reads;
        this.branches = branches;
        this.years = years;
        this.numbers = numbers;
        this.permissions = permissions;
        this.stock = stock;
        this.approvals = approvals;
        this.audit = audit;
        this.events = events;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional
    public ReturnDetail post(UUID id, String settleModeText, String ifMatch, UUID key) {
        permissions.require(SalesReturnDraftService.MANAGE);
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
        if ("POSTED".equals(before.status()) && key != null && store.saleReturnPostedWithKey(tenantId, id, key)) {
            return before;
        }
        if (Versions.fromIfMatch(ifMatch) != before.version()) {
            throw new MenoException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        if (!"DRAFT".equals(before.status())) {
            throw new MenoException(HttpStatus.CONFLICT, "RETURNS_SALES_NOT_POSTABLE",
                    "Only a draft return can be posted.");
        }
        var header = store.saleHeader(tenantId, id).orElseThrow(() -> new MenoException(HttpStatus.CONFLICT,
                "RETURNS_SALES_NOT_POSTABLE", "Only a return against an invoice can be posted."));
        String settle = settle(settleModeText, header.partyId());

        List<ReturnStock.Line> back = new ArrayList<>();
        List<ReturnPostingStore.SaleLine> lines = store.saleLines(tenantId, id);
        List<ReturnPostingStore.Amounts> amounts = new ArrayList<>();
        LocalDate today = LocalDate.now(clock.withZone(INDIA));
        for (ReturnPostingStore.SaleLine l : lines) {
            if (restocks(l)) {
                if (l.batchId() == null) {
                    throw refuse("RETURNS_SALES_BATCH_MISSING", l.itemName() + " has no batch to go back into.");
                }
                if (l.expiry() != null && l.expiry().isBefore(today)) {
                    throw refuse("RETURNS_SALES_EXPIRED_NOT_SALEABLE", l.itemName()
                            + " has expired and can't go back to saleable stock. Mark it not saleable in inspection.");
                }
                back.add(new ReturnStock.Line(l.id(), l.batchId(), l.qty()));
            }
            amounts.add(new ReturnPostingStore.Amounts(part(l.soldTaxable(), l), part(l.soldCgst(), l),
                    part(l.soldSgst(), l), part(l.soldIgst(), l), part(l.soldCess(), l), BigDecimal.ZERO,
                    part(l.soldTotal(), l)));
        }
        ReturnPostingStore.Amounts total = total(amounts);
        approve(before, total.grand(), userId);

        boolean gst = !today.isAfter(ReturnPostingRules.taxCutoff(header.invoiceDate(), properties.month(),
                properties.day()));
        ReturnPostingStore.Amounts credit = gst ? total : new ReturnPostingStore.Amounts(total.grand(),
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, total.grand());

        UUID fyId = years.on(header.branchId(), today)
                .orElseThrow(() -> refuse("RETURNS_SALES_NO_FINANCIAL_YEAR",
                        "There is no financial year for today's date. Ask the owner to set up the books."))
                .id();
        String docNo = numbers.next(header.branchId(), DOC_TYPE, fyId, null).number();
        UUID noteId = Uuids.v7();
        Instant now = clock.instant();

        if (!back.isEmpty()) {
            stock.takeBack(tenantId, header.branchId(), id, back, userId);
        }
        for (int i = 0; i < lines.size(); i++) {
            store.saleLineAmounts(tenantId, lines.get(i).id(), amounts.get(i), userId, now);
        }
        store.markSaleReturnPosted(tenantId, id, total, userId, now);
        store.insertCreditNote(new ReturnPostingStore.Note(noteId, tenantId, header.branchId(), fyId, docNo, today,
                header.partyId(), header.customerName(), header.customerGstin(), id, header.invoiceId(), settle, gst,
                "Sales return " + before.returnNo(), credit, key, userId, now));
        events.publishEvent(new ReturnNoteEvents.CreditNotePosted(tenantId, header.branchId(), noteId, docNo, today,
                header.partyId(), header.customerName(), credit.taxable(), credit.cgst(), credit.sgst(),
                credit.igst(), credit.cess(), credit.roundOff(), credit.grand(), settle, false));

        ReturnDetail after = reads.read(tenantId, id);
        Map<String, Object> was = new LinkedHashMap<>();
        was.put("status", "DRAFT");
        Map<String, Object> is = new LinkedHashMap<>();
        is.put("status", "POSTED");
        is.put("creditNote", docNo);
        is.put("total", money(total.grand()));
        is.put("settle", settle);
        is.put("restockedLines", back.size());
        is.put("gstAdjusted", gst);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SALES_RETURN, id,
                "Posted sales return " + before.returnNo() + " with credit note " + docNo).before(was).after(is));
        return after;
    }

    /** The pharmacist's inspection, when there is one, decides; else what was said on the return. */
    private static boolean restocks(ReturnPostingStore.SaleLine l) {
        if (l.inspectionResult() != null) {
            return "SALEABLE".equals(l.inspectionResult());
        }
        if ("PENDING".equals(l.restockState())) {
            throw refuse("RETURNS_SALES_CONDITION_PENDING",
                    "Inspect " + l.itemName() + " first: it isn't marked saleable or not saleable.");
        }
        return "SALEABLE".equals(l.restockState());
    }

    private String settle(String text, UUID partyId) {
        String code = text == null ? "" : text.trim();
        String found = settlements.settleOptions().stream().map(RateNoteStore.Settle::code).filter(code::equals)
                .findFirst().orElseThrow(() -> new MenoException(HttpStatus.BAD_REQUEST,
                        "RETURNS_SALES_SETTLE_INVALID", "Choose how the customer is settled.")
                        .setProperty("field", "settleMode"));
        if (partyId == null && !"REFUND".equals(found)) {
            throw new MenoException(HttpStatus.UNPROCESSABLE_ENTITY, "RETURNS_SALES_SETTLE_NEEDS_CUSTOMER",
                    "A walk-in bill has no account. Choose refund.").setProperty("field", "settleMode");
        }
        return found;
    }

    /** A return above the owner's value needs a second person (PLT-19). */
    private void approve(ReturnDetail r, BigDecimal grand, UUID userId) {
        ApprovalGate.Result result = approvals.check("RETURN", r.id(), r.returnNo(), r.branchId(), grand,
                "Sales return " + r.returnNo() + ", ₹" + money(grand), userId);
        if (result.outcome() == ApprovalGate.Outcome.PENDING) {
            throw new MenoException(HttpStatus.CONFLICT, "RETURNS_SALES_APPROVAL_PENDING",
                    "This return is waiting for approval. Post it once it is approved.");
        }
    }

    private static BigDecimal part(BigDecimal soldAmount, ReturnPostingStore.SaleLine l) {
        return SalesReturnRules.prorate(soldAmount, l.qty(), l.soldQty());
    }

    private static ReturnPostingStore.Amounts total(List<ReturnPostingStore.Amounts> lines) {
        BigDecimal taxable = sum(lines, ReturnPostingStore.Amounts::taxable);
        BigDecimal cgst = sum(lines, ReturnPostingStore.Amounts::cgst);
        BigDecimal sgst = sum(lines, ReturnPostingStore.Amounts::sgst);
        BigDecimal igst = sum(lines, ReturnPostingStore.Amounts::igst);
        BigDecimal cess = sum(lines, ReturnPostingStore.Amounts::cess);
        BigDecimal grand = sum(lines, ReturnPostingStore.Amounts::grand).setScale(2, RoundingMode.HALF_UP);
        BigDecimal round = grand.subtract(taxable.add(cgst).add(sgst).add(igst).add(cess));
        return new ReturnPostingStore.Amounts(taxable, cgst, sgst, igst, cess, round, grand);
    }

    private static BigDecimal sum(List<ReturnPostingStore.Amounts> lines,
            Function<ReturnPostingStore.Amounts, BigDecimal> part) {
        return lines.stream().map(part).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static String money(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static MenoException refuse(String code, String message) {
        return new MenoException(HttpStatus.UNPROCESSABLE_ENTITY, code, message);
    }
}
