package com.setupsworks.marunthagam.modules.returns.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.MonthDay;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.approval.api.ApprovalGate;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.inventory.api.DamagedStock;
import com.setupsworks.marunthagam.modules.inventory.api.StockReturns;
import com.setupsworks.marunthagam.modules.returns.api.ReturnNoteEvents;
import com.setupsworks.marunthagam.modules.returns.repository.PurchaseReturnWriteStore;
import com.setupsworks.marunthagam.modules.returns.repository.RateNoteStore;
import com.setupsworks.marunthagam.modules.returns.repository.ReturnPostStore;
import com.setupsworks.marunthagam.modules.returns.repository.SalesReturnWriteStore;
import com.setupsworks.marunthagam.modules.sales.api.ReturnCredits;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchFiscalYear;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Posts a draft return (RET-01, RET-02, RET-03): stock, the credit or debit note and, through
 * {@link ReturnNoteEvents}, the voucher, all in one transaction. A posted return is never edited.
 *
 * <p>Rules: a purchase return's GST is the rate and split the supplier billed for that batch (a batch never bought from
 * them can't be posted); a sales return is posted only when every line is inspected, and only saleable lines go back to
 * stock; a credit note that reduces GST is refused after the configured last date following the invoice's financial
 * year (R-08, CGST section 34(2)). A return without its bill (RET-09) carries no GST and is posted by a manager.
 */
@Service
public class ReturnPostingService {

    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    static final String APPROVAL_TYPE = "RETURN";

    private final ReturnPostStore store;
    private final PurchaseReturnWriteStore purchaseWrites;
    private final SalesReturnWriteStore salesWrites;
    private final PurchaseReturnService purchaseReads;
    private final SalesReturnService salesReads;
    private final RateNoteStore settlements;
    private final StockReturns stock;
    private final DamagedStock damaged;
    private final ReturnCredits credits;
    private final NoBillReturnService noBill;
    private final ReturnBranches branches;
    private final BranchFiscalYear years;
    private final NumberSeriesFacade numbers;
    private final ApprovalGate approvals;
    private final ApplicationEventPublisher events;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;
    private final MonthDay creditNoteLastDay;

    ReturnPostingService(ReturnPostStore store, PurchaseReturnWriteStore purchaseWrites,
            SalesReturnWriteStore salesWrites, PurchaseReturnService purchaseReads, SalesReturnService salesReads,
            RateNoteStore settlements, StockReturns stock, DamagedStock damaged, ReturnCredits credits, NoBillReturnService noBill, ReturnBranches branches, BranchFiscalYear years,
            NumberSeriesFacade numbers, ApprovalGate approvals, ApplicationEventPublisher events,
            PermissionChecker permissions, AuditRecorder audit, Clock clock,
            @Value("${meno.returns.sales.credit-note-last-month-day:--11-30}") String creditNoteLastDay) {
        this.store = store;
        this.purchaseWrites = purchaseWrites;
        this.salesWrites = salesWrites;
        this.purchaseReads = purchaseReads;
        this.salesReads = salesReads;
        this.settlements = settlements;
        this.stock = stock;
        this.damaged = damaged;
        this.credits = credits;
        this.noBill = noBill;
        this.branches = branches;
        this.years = years;
        this.numbers = numbers;
        this.approvals = approvals;
        this.events = events;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
        this.creditNoteLastDay = MonthDay.parse(creditNoteLastDay);
    }

    @Transactional
    public PurchaseReturnService.ReturnDetail postPurchase(UUID id, String ifMatch, UUID key) {
        permissions.require(PurchaseReturnDraftService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        if (!purchaseWrites.lock(tenantId, id)) {
            throw PurchaseReturnService.notFound();
        }
        var before = purchaseReads.read(tenantId, id);
        requireBranch(tenantId, before.branchId(), PurchaseReturnService.notFound());
        if ("POSTED".equals(before.status()) && key != null
                && store.debitNoteKey(tenantId, id).filter(key::equals).isPresent()) {
            return before;
        }
        requireDraft(before.status(), before.version(), ifMatch);
        List<ReturnPostStore.PurchaseLine> lines = store.purchaseLines(tenantId, id, before.supplier().id());
        UUID userId = TenantContext.userId().orElse(null);
        Instant now = clock.instant();
        BigDecimal taxable = BigDecimal.ZERO;
        BigDecimal cgst = BigDecimal.ZERO;
        BigDecimal sgst = BigDecimal.ZERO;
        BigDecimal igst = BigDecimal.ZERO;
        for (var l : lines) {
            if (l.gstRate() == null) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "RETURNS_BATCH_NOT_BOUGHT",
                        l.itemName() + ": there is no posted purchase invoice of this batch from "
                                + before.supplier().name() + ", so its GST is unknown.");
            }
            BigDecimal tax = l.taxed() ? l.taxable().multiply(l.gstRate()).divide(HUNDRED, 2, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO;
            BigDecimal c = l.interState() ? BigDecimal.ZERO : tax.divide(BigDecimal.valueOf(2), 2, RoundingMode.HALF_UP);
            BigDecimal s = l.interState() ? BigDecimal.ZERO : tax.subtract(c);
            BigDecimal i = l.interState() ? tax : BigDecimal.ZERO;
            store.setPurchaseLineTax(tenantId, l.id(), l.gstRate(), c, s, i, l.taxable().add(tax), userId, now);
            taxable = taxable.add(l.taxable());
            cgst = cgst.add(c);
            sgst = sgst.add(s);
            igst = igst.add(i);
        }
        BigDecimal grand = taxable.add(cgst).add(sgst).add(igst);
        approve(id, before.docNo(), before.branchId(), grand, "Purchase return " + before.docNo() + " to "
                + before.supplier().name(), userId);
        if (before.fromDamaged()) {
            damaged.toSupplier(tenantId, before.branchId(), id,
                    lines.stream().map(l -> new DamagedStock.Line(l.id(), l.batchId(), l.qty())).toList(), userId);
        } else {
            stock.toSupplier(tenantId, before.branchId(), id,
                    lines.stream().map(l -> new StockReturns.Line(l.id(), l.batchId(), l.qty())).toList(), userId);
        }
        store.markPurchaseReturnPosted(tenantId, id, cgst, sgst, igst, grand, userId, now);
        LocalDate today = today();
        UUID fyId = financialYear(before.branchId(), today);
        String docNo = numbers.next(before.branchId(), "DN", fyId, null).number();
        UUID noteId = store.insertDebitNote(new ReturnPostStore.Note(tenantId, before.branchId(), fyId, docNo, today,
                before.supplier().id(), id, taxable, cgst, sgst, igst, BigDecimal.ZERO, BigDecimal.ZERO, grand, key,
                userId, now));
        events.publishEvent(new ReturnNoteEvents.DebitNotePosted(tenantId, before.branchId(),
                noteId, docNo, today, before.supplier().id(), taxable, cgst, sgst, igst,
                BigDecimal.ZERO, grand, false, settlements.returnInputCredit(tenantId, id)));
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.PURCHASE_RETURN, id,
                "Posted purchase return " + before.docNo() + " with debit note " + docNo)
                .before(Map.of("status", "DRAFT"))
                .after(Map.of("status", "POSTED", "debitNote", docNo, "grandTotal", grand.toPlainString())));
        return purchaseReads.read(tenantId, id);
    }

    /** A return taken offline: the day, and the credit note number the computer gave it ({@code number} null: the branch's next). */
    public record Offline(LocalDate day, UUID deviceId, String number) {
    }

    @Transactional
    public SalesReturnService.ReturnDetail postSales(UUID id, String settleText, String ifMatch, UUID key) {
        return postSales(id, settleText, ifMatch, key, null);
    }

    @Transactional
    public SalesReturnService.ReturnDetail postSales(UUID id, String settleText, String ifMatch, UUID key, Offline offline) {
        permissions.require(SalesReturnDraftService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        if (!salesWrites.lock(tenantId, id)) {
            throw SalesReturnService.notFound();
        }
        var before = salesReads.read(tenantId, id);
        requireBranch(tenantId, before.branchId(), SalesReturnService.notFound());
        if ("POSTED".equals(before.status()) && key != null
                && store.creditNoteKey(tenantId, id).filter(key::equals).isPresent()) {
            return before;
        }
        requireDraft(before.status(), before.version(), ifMatch);
        String settle = settlements.settleOptions().stream().map(RateNoteStore.Settle::code)
                .filter(c -> c.equals(settleText)).findFirst().orElseThrow(() -> new MarunthagamException(
                        HttpStatus.BAD_REQUEST, "RETURNS_SETTLE_MODE_INVALID", "Choose how the customer is settled.")
                        .setProperty("field", "settleMode"));
        var invoice = before.invoice() == null ? null
                : store.invoice(tenantId, before.invoice().id()).orElse(null);
        if (before.noBill()) {
            noBill.requirePosting();
        } else if (invoice == null || !"POSTED".equals(invoice.status())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "RETURNS_SALES_INVOICE_NOT_POSTED",
                    "The invoice of this return is no longer posted.");
        }
        boolean exchange = "EXCHANGE".equals(settle);
        if (before.partyId() == null && !"REFUND".equals(settle) && !exchange) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "RETURNS_SETTLE_NEEDS_CUSTOMER",
                    "A walk-in customer has no account. Choose refund or exchange.").setProperty("field", "settleMode");
        }
        List<ReturnPostStore.SaleLine> lines = store.saleLines(tenantId, id);
        if (lines.stream().anyMatch(l -> "PENDING".equals(l.restockState()))) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "RETURNS_INSPECTION_PENDING",
                    "Mark every line saleable or not saleable under Return inspection first.");
        }
        List<StockReturns.Line> back = new ArrayList<>();
        for (var l : lines) {
            if (!"SALEABLE".equals(l.restockState())) {
                continue;
            }
            if (l.batchId() == null) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "RETURNS_BATCH_UNKNOWN",
                        l.itemName() + " has no batch on the invoice, so it can't go back into stock.");
            }
            back.add(new StockReturns.Line(l.id(), l.batchId(), l.qty()));
        }
        BigDecimal taxable = new BigDecimal(before.taxableTotal());
        BigDecimal cgst = new BigDecimal(before.cgstTotal());
        BigDecimal sgst = new BigDecimal(before.sgstTotal());
        BigDecimal igst = new BigDecimal(before.igstTotal());
        BigDecimal grand = new BigDecimal(before.net());
        if (exchange) {
            // The next bill is paid in paise, so nothing smaller may stay behind on the credit.
            grand = grand.setScale(2, RoundingMode.HALF_UP);
            if (grand.signum() <= 0) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "RETURNS_EXCHANGE_NO_VALUE",
                        "This return has no value to use on another bill.").setProperty("field", "settleMode");
            }
        }
        BigDecimal cess = lines.stream().map(ReturnPostStore.SaleLine::cess).filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal roundOff = grand.subtract(taxable).subtract(cgst).subtract(sgst).subtract(igst).subtract(cess);
        LocalDate today = offline == null ? today() : offline.day();
        if (cgst.add(sgst).add(igst).add(cess).signum() > 0 && invoice != null
                && today.isAfter(lastCreditDate(invoice.docDate()))) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "RETURNS_CREDIT_NOTE_TOO_LATE",
                    "The last date for a GST credit note on this invoice was " + lastCreditDate(invoice.docDate())
                            + ". Raise a financial note instead.");
        }
        UUID userId = TenantContext.userId().orElse(null);
        Instant now = clock.instant();
        approve(id, before.returnNo(), before.branchId(), grand, "Sales return " + before.returnNo(), userId);
        if (!back.isEmpty()) {
            stock.fromCustomer(tenantId, before.branchId(), id, back, userId);
        }
        // The rest can't be sold: it waits in damaged stock. A line without a batch has nowhere to be kept.
        damaged.fromCustomer(tenantId, before.branchId(), id, lines.stream()
                .filter(l -> !"SALEABLE".equals(l.restockState()) && l.batchId() != null)
                .map(l -> new DamagedStock.Line(l.id(), l.batchId(), l.qty())).toList(), userId);
        store.markSalesReturnPosted(tenantId, id, cess, roundOff, userId, now);
        UUID fyId = financialYear(before.branchId(), today);
        if (offline != null && offline.number() != null && store.creditNoteNoUsed(tenantId, before.branchId(), fyId, offline.number())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "RETURNS_OFFLINE_NUMBER_USED",
                    "Credit note number " + offline.number() + " is already on another credit note.");
        }
        String docNo = (offline == null || offline.number() == null ? numbers.next(before.branchId(), "CN", fyId, null)
                : numbers.issued(before.branchId(), "CN", fyId, offline.deviceId(), offline.number())).number();
        UUID noteId = store.insertCreditNote(new ReturnPostStore.Note(tenantId, before.branchId(), fyId, docNo, today,
                before.partyId(), id, taxable, cgst, sgst, igst, cess, roundOff, grand, key, userId, now),
                invoice == null ? null : before.invoice().id(), before.customerName(),
                invoice == null ? null : invoice.gstin(), settle);
        if (exchange) {
            credits.hold(tenantId, new ReturnCredits.NewCredit(before.branchId(), noteId, docNo, grand, before.partyId(), today));
        }
        events.publishEvent(new ReturnNoteEvents.CreditNotePosted(tenantId, before.branchId(),
                noteId, docNo, today, before.partyId(), before.customerName(), taxable,
                cgst, sgst, igst, cess, roundOff, grand, settle, false));
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SALES_RETURN, id,
                "Posted sales return " + before.returnNo() + " with credit note " + docNo)
                .before(Map.of("status", "DRAFT"))
                .after(Map.of("status", "POSTED", "creditNote", docNo, "settleMode", settle, "restockedLines",
                        back.stream().map(l -> l.lineId().toString()).collect(Collectors.joining(",")))));
        return salesReads.read(tenantId, id);
    }

    /** The configured day following the end of the financial year (April to March) of the invoice. */
    private LocalDate lastCreditDate(LocalDate invoiceDate) {
        int yearEnd = invoiceDate.getMonthValue() >= 4 ? invoiceDate.getYear() + 1 : invoiceDate.getYear();
        return creditNoteLastDay.atYear(yearEnd);
    }

    private void approve(UUID id, String docNo, UUID branchId, BigDecimal total, String summary, UUID userId) {
        String line = summary.length() > 200 ? summary.substring(0, 200) : summary;
        if (approvals.check(APPROVAL_TYPE, id, docNo, branchId, total, line, userId).outcome()
                == ApprovalGate.Outcome.PENDING) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "RETURNS_APPROVAL_PENDING",
                    "This return is waiting for approval. Post it once it is approved.");
        }
    }

    private void requireBranch(UUID tenantId, UUID branchId, MarunthagamException notFound) {
        if (branches.usable(tenantId).stream().map(BranchSummary::id).noneMatch(branchId::equals)) {
            throw notFound;
        }
    }

    private static void requireDraft(String status, long version, String ifMatch) {
        if (Versions.fromIfMatch(ifMatch) != version) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        if (!"DRAFT".equals(status)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "RETURNS_NOT_POSTABLE", "Only a draft return can be posted.");
        }
    }

    private UUID financialYear(UUID branchId, LocalDate date) {
        return years.on(branchId, date).orElseThrow(() -> new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY,
                "RETURNS_NO_FINANCIAL_YEAR",
                "There is no financial year for today's date. Ask the owner to set up the books.")).id();
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(INDIA));
    }
}
