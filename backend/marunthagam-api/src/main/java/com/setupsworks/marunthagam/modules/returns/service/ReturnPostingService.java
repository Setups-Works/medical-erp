package com.setupsworks.marunthagam.modules.returns.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.MonthDay;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.inventory.api.DamagedStock;
import com.setupsworks.marunthagam.modules.inventory.api.StockReturns;
import com.setupsworks.marunthagam.modules.returns.api.ReturnNoteEvents;
import com.setupsworks.marunthagam.modules.returns.domain.NoteNumber;
import com.setupsworks.marunthagam.modules.returns.domain.NoteTotals;
import com.setupsworks.marunthagam.modules.returns.domain.SalesCreditNote;
import com.setupsworks.marunthagam.modules.returns.domain.SalesReturn;
import com.setupsworks.marunthagam.modules.returns.domain.SalesReturnLine;
import com.setupsworks.marunthagam.modules.returns.domain.SalesReturnRules;
import com.setupsworks.marunthagam.modules.returns.domain.SalesReturnRules.RestockState;
import com.setupsworks.marunthagam.modules.returns.domain.SalesReturnStatus;
import com.setupsworks.marunthagam.modules.returns.domain.SoldBill;
import com.setupsworks.marunthagam.modules.returns.domain.SoldLine;
import com.setupsworks.marunthagam.modules.returns.dto.response.SalesReturnDetailResponse;
import com.setupsworks.marunthagam.modules.returns.repository.SalesCreditNoteRepository;
import com.setupsworks.marunthagam.modules.returns.repository.SalesReturnLineRepository;
import com.setupsworks.marunthagam.modules.returns.repository.SalesReturnRepository;
import com.setupsworks.marunthagam.modules.returns.repository.SoldBillRepository;
import com.setupsworks.marunthagam.modules.returns.repository.SoldLineRepository;
import com.setupsworks.marunthagam.modules.sales.api.ReturnCredits;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Posts a draft sales return (RET-01, RET-02): stock, the credit note and, through
 * {@link ReturnNoteEvents}, the voucher, all in one transaction. A posted return is never edited.
 *
 * <p>Rules: a sales return is posted only when every line is inspected, and only saleable lines go back to
 * stock; a credit note that reduces GST is refused after the configured last date following the invoice's financial
 * year (R-08, CGST section 34(2)). A return without its bill (RET-09) carries no GST and is posted by a manager.
 */
@Service
public class ReturnPostingService {

    private final SalesReturnRepository returns;
    private final SalesReturnLineRepository returnLines;
    private final SoldBillRepository bills;
    private final SoldLineRepository soldLines;
    private final SalesCreditNoteRepository creditNotes;
    private final SalesReturnService reads;
    private final LookupLists lookups;
    private final StockReturns stock;
    private final DamagedStock damaged;
    private final ReturnCredits credits;
    private final NoBillReturnService noBill;
    private final ReturnPostingChecks checks;
    private final NumberSeriesFacade numbers;
    private final ApplicationEventPublisher events;
    private final AuditRecorder audit;
    private final Clock clock;
    private final MonthDay creditNoteLastDay;

    ReturnPostingService(SalesReturnRepository returns, SalesReturnLineRepository returnLines, SoldBillRepository bills,
            SoldLineRepository soldLines, SalesCreditNoteRepository creditNotes, SalesReturnService reads,
            LookupLists lookups, StockReturns stock, DamagedStock damaged, ReturnCredits credits,
            NoBillReturnService noBill, ReturnPostingChecks checks, NumberSeriesFacade numbers,
            ApplicationEventPublisher events, AuditRecorder audit, Clock clock,
            @Value("${meno.returns.sales.credit-note-last-month-day:--11-30}") String creditNoteLastDay) {
        this.returns = returns;
        this.returnLines = returnLines;
        this.bills = bills;
        this.soldLines = soldLines;
        this.creditNotes = creditNotes;
        this.reads = reads;
        this.lookups = lookups;
        this.stock = stock;
        this.damaged = damaged;
        this.credits = credits;
        this.noBill = noBill;
        this.checks = checks;
        this.numbers = numbers;
        this.events = events;
        this.audit = audit;
        this.clock = clock;
        this.creditNoteLastDay = MonthDay.parse(creditNoteLastDay);
    }

    /** A return taken offline: the day, and the credit note number the computer gave it ({@code number} null: the branch's next). */
    public record Offline(LocalDate day, UUID deviceId, String number) {
    }

    @Transactional
    public SalesReturnDetailResponse postSales(UUID id, String settleText, long version, UUID key) {
        return postSales(id, settleText, version, key, null);
    }

    @Transactional
    public SalesReturnDetailResponse postSales(UUID id, String settleText, long version, UUID key, Offline offline) {
        UUID tenantId = TenantContext.requireTenantId();
        SalesReturn goods = returns.findForUpdate(tenantId, id).orElseThrow(SalesReturnService::notFound);
        UUID branchId = goods.getPlace().getId();
        checks.requireBranch(tenantId, branchId, SalesReturnService.notFound());
        if (goods.getStatus() == SalesReturnStatus.POSTED && key != null
                && creditNotes.existsByTenantIdAndSalesReturnIdAndIdempotencyKey(tenantId, id, key)) {
            return reads.detail(goods);
        }
        ReturnPostingChecks.requireDraft(goods.getStatus() == SalesReturnStatus.DRAFT, goods.getVersion(), version);
        if (settleText == null || !lookups.contains(RateNoteService.SETTLE_MODES, settleText)) {
            throw new MarunthagamException(ErrorKind.INVALID, "RETURNS_SETTLE_MODE_INVALID",
                    "Choose how the customer is settled.").setProperty("field", "settleMode");
        }
        // Held first, so none is inspected again and the invoice isn't cancelled while the return is posted.
        returnLines.findAllForUpdate(tenantId, id);
        SoldBill bill = goods.getBill();
        if (bill == null) {
            noBill.requirePosting();
        } else if (bills.lock(tenantId, bill.getId()).filter("POSTED"::equals).isEmpty()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "RETURNS_SALES_INVOICE_NOT_POSTED",
                    "The invoice of this return is no longer posted.");
        }
        boolean exchange = "EXCHANGE".equals(settleText);
        if (goods.getParty() == null && !"REFUND".equals(settleText) && !exchange) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "RETURNS_SETTLE_NEEDS_CUSTOMER",
                    "A walk-in customer has no account. Choose refund or exchange.").setProperty("field", "settleMode");
        }
        List<SalesReturnLine> lines = returnLines.findByTenantIdAndSalesReturnIdOrderByLineNo(tenantId, id);
        List<StockReturns.Line> back = saleable(lines);
        NoteTotals drafted = goods.getTotals();
        NoteTotals totals = noteTotals(drafted, cess(tenantId, bill, lines), exchange);
        LocalDate today = offline == null ? checks.today() : offline.day();
        if (totals.getGst().add(totals.getCess()).signum() > 0 && bill != null
                && today.isAfter(lastCreditDate(bill.getDocDate()))) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "RETURNS_CREDIT_NOTE_TOO_LATE",
                    "The last date for a GST credit note on this invoice was " + lastCreditDate(bill.getDocDate())
                            + ". Raise a financial note instead.");
        }
        UUID userId = TenantContext.userId().orElse(null);
        Instant now = clock.instant();
        checks.approve(id, goods.getReturnNo(), branchId, totals.getGrand(), "Sales return " + goods.getReturnNo(), userId);
        if (!back.isEmpty()) {
            stock.fromCustomer(tenantId, branchId, id, back, userId);
        }
        // The rest can't be sold: it waits in damaged stock. A line without a batch has nowhere to be kept.
        damaged.fromCustomer(tenantId, branchId, id, lines.stream()
                .filter(l -> l.getRestockState() != RestockState.SALEABLE && l.getBatch() != null)
                .map(l -> new DamagedStock.Line(l.getId(), l.getBatch().getId(), l.getQty())).toList(), userId);
        // The return keeps its own total; only the note of an exchange is rounded to paise.
        goods.post(new NoteTotals(drafted.getTaxable(), drafted.getCgst(), drafted.getSgst(), drafted.getIgst(),
                totals.getCess(), totals.getRoundOff(), drafted.getGrand()), userId, now);
        returns.flush();
        NoteNumber number = number(tenantId, branchId, today, offline);
        SalesCreditNote note = creditNotes.saveAndFlush(
                SalesCreditNote.ofReturn(goods, number, settleText, totals, key, userId, now)); // the voucher is posted from it
        UUID partyId = goods.getParty() == null ? null : goods.getParty().getId();
        if (exchange) {
            credits.hold(tenantId, new ReturnCredits.NewCredit(branchId, note.getId(), number.docNo(), totals.getGrand(),
                    partyId, today));
        }
        events.publishEvent(new ReturnNoteEvents.CreditNotePosted(tenantId, branchId, note.getId(), number.docNo(), today,
                partyId, goods.getPartyName(), totals.getTaxable(), totals.getCgst(), totals.getSgst(), totals.getIgst(),
                totals.getCess(), totals.getRoundOff(), totals.getGrand(), settleText, false));
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SALES_RETURN, id,
                "Posted sales return " + goods.getReturnNo() + " with credit note " + number.docNo())
                .before(Map.of("status", "DRAFT"))
                .after(Map.of("status", "POSTED", "creditNote", number.docNo(), "settleMode", settleText, "restockedLines",
                        back.stream().map(l -> l.lineId().toString()).collect(Collectors.joining(",")))));
        return reads.detail(goods);
    }

    /** What goes back to its batch. Every line must have been inspected. */
    private static List<StockReturns.Line> saleable(List<SalesReturnLine> lines) {
        if (lines.stream().anyMatch(l -> l.getRestockState() == RestockState.PENDING)) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "RETURNS_INSPECTION_PENDING",
                    "Mark every line saleable or not saleable under Return inspection first.");
        }
        List<StockReturns.Line> back = new ArrayList<>();
        for (SalesReturnLine l : lines) {
            if (l.getRestockState() != RestockState.SALEABLE) {
                continue;
            }
            if (l.getBatch() == null) {
                throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "RETURNS_BATCH_UNKNOWN",
                        l.getItemName() + " has no batch on the invoice, so it can't go back into stock.");
            }
            back.add(new StockReturns.Line(l.getId(), l.getBatch().getId(), l.getQty()));
        }
        return back;
    }

    /** Each line's share of the sold line's cess. */
    private BigDecimal cess(UUID tenantId, SoldBill bill, List<SalesReturnLine> lines) {
        if (bill == null) {
            return BigDecimal.ZERO;
        }
        Map<UUID, SoldLine> sold = soldLines.findByTenantIdAndInvoiceIdOrderByLineNo(tenantId, bill.getId()).stream()
                .collect(Collectors.toMap(SoldLine::getId, Function.identity()));
        return lines.stream().map(l -> sold.get(l.getSalesLineId()) == null ? BigDecimal.ZERO
                : SalesReturnRules.prorate(sold.get(l.getSalesLineId()).getCess(), l.getQty(),
                        sold.get(l.getSalesLineId()).getQty())).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static NoteTotals noteTotals(NoteTotals drafted, BigDecimal cess, boolean exchange) {
        BigDecimal grand = drafted.getGrand();
        if (exchange) {
            // The next bill is paid in paise, so nothing smaller may stay behind on the credit.
            grand = grand.setScale(2, RoundingMode.HALF_UP);
            if (grand.signum() <= 0) {
                throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "RETURNS_EXCHANGE_NO_VALUE",
                        "This return has no value to use on another bill.").setProperty("field", "settleMode");
            }
        }
        BigDecimal roundOff = grand.subtract(drafted.getTaxable()).subtract(drafted.getCgst())
                .subtract(drafted.getSgst()).subtract(drafted.getIgst()).subtract(cess);
        return new NoteTotals(drafted.getTaxable(), drafted.getCgst(), drafted.getSgst(), drafted.getIgst(), cess,
                roundOff, grand);
    }

    /** The branch's next credit note number, or the one the computer gave while it was offline. */
    private NoteNumber number(UUID tenantId, UUID branchId, LocalDate today, Offline offline) {
        UUID fyId = checks.financialYear(branchId, today);
        if (offline == null || offline.number() == null) {
            return new NoteNumber(fyId, numbers.next(branchId, "CN", fyId, null).number(), today);
        }
        if (creditNotes.existsByTenantIdAndPlaceIdAndFyIdAndDocNo(tenantId, branchId, fyId, offline.number())) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "RETURNS_OFFLINE_NUMBER_USED",
                    "Credit note number " + offline.number() + " is already on another credit note.");
        }
        return new NoteNumber(fyId, numbers.issued(branchId, "CN", fyId, offline.deviceId(), offline.number()).number(),
                today);
    }

    /** The configured day following the end of the financial year (April to March) of the invoice. */
    private LocalDate lastCreditDate(LocalDate invoiceDate) {
        int yearEnd = invoiceDate.getMonthValue() >= 4 ? invoiceDate.getYear() + 1 : invoiceDate.getYear();
        return creditNoteLastDay.atYear(yearEnd);
    }
}
