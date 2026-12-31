package com.setupsworks.marunthagam.modules.returns.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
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
import com.setupsworks.marunthagam.modules.returns.domain.PurchaseDebitNote;
import com.setupsworks.marunthagam.modules.returns.domain.PurchaseReturn;
import com.setupsworks.marunthagam.modules.returns.domain.PurchaseReturnLine;
import com.setupsworks.marunthagam.modules.returns.domain.PurchaseReturnStatus;
import com.setupsworks.marunthagam.modules.returns.dto.response.PurchaseReturnDetailResponse;
import com.setupsworks.marunthagam.modules.returns.repository.PurchaseDebitNoteRepository;
import com.setupsworks.marunthagam.modules.returns.repository.PurchaseReturnRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Posts a draft purchase return (RET-03): the stock, the debit note and, through {@link ReturnNoteEvents}, the voucher,
 * all in one transaction. Its GST is the rate and split the supplier billed for that batch: a batch never bought from
 * them can't be posted. Needs {@code returns.purchase.manage} (checked on the controller).
 */
@Service
public class PurchaseReturnPostingService {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    static final String NOTE_TYPE = "DN";

    private final PurchaseReturnRepository returns;
    private final PurchaseDebitNoteRepository debitNotes;
    private final PurchaseReturnService reads;
    private final ReturnPostingChecks checks;
    private final StockReturns stock;
    private final DamagedStock damaged;
    private final NumberSeriesFacade numbers;
    private final ApplicationEventPublisher events;
    private final AuditRecorder audit;
    private final Clock clock;

    PurchaseReturnPostingService(PurchaseReturnRepository returns, PurchaseDebitNoteRepository debitNotes,
            PurchaseReturnService reads, ReturnPostingChecks checks, StockReturns stock, DamagedStock damaged,
            NumberSeriesFacade numbers, ApplicationEventPublisher events, AuditRecorder audit, Clock clock) {
        this.returns = returns;
        this.debitNotes = debitNotes;
        this.reads = reads;
        this.checks = checks;
        this.stock = stock;
        this.damaged = damaged;
        this.numbers = numbers;
        this.events = events;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional
    public PurchaseReturnDetailResponse post(UUID id, long version, UUID key) {
        UUID tenantId = TenantContext.requireTenantId();
        PurchaseReturn goods = returns.findForUpdate(tenantId, id).orElseThrow(PurchaseReturnService::notFound);
        UUID branchId = goods.getPlace().getId();
        checks.requireBranch(tenantId, branchId, PurchaseReturnService.notFound());
        returns.findWithLines(tenantId, id); // reads the lines and names into the locked return
        if (goods.getStatus() == PurchaseReturnStatus.POSTED && key != null
                && debitNotes.existsByTenantIdAndPurchaseReturnIdAndIdempotencyKey(tenantId, id, key)) {
            return reads.detail(goods);
        }
        ReturnPostingChecks.requireDraft(goods.getStatus() == PurchaseReturnStatus.DRAFT, goods.getVersion(), version);
        UUID supplierId = goods.getParty().getId();
        UUID userId = TenantContext.userId().orElse(null);
        Instant now = clock.instant();
        NoteTotals totals = tax(goods, returns.boughtTaxes(tenantId, id, supplierId), userId, now);
        checks.approve(id, goods.getDocNo(), branchId, totals.getGrand(), "Purchase return " + goods.getDocNo() + " to "
                + goods.getParty().getName(), userId);
        if (goods.isFromDamaged()) {
            damaged.toSupplier(tenantId, branchId, id, goods.getLines().stream()
                    .map(l -> new DamagedStock.Line(l.getId(), l.getBatch().getId(), l.getQty())).toList(), userId);
        } else {
            stock.toSupplier(tenantId, branchId, id, goods.getLines().stream()
                    .map(l -> new StockReturns.Line(l.getId(), l.getBatch().getId(), l.getQty())).toList(), userId);
        }
        goods.post(totals, userId, now);
        LocalDate today = checks.today();
        UUID fyId = checks.financialYear(branchId, today);
        String docNo = numbers.next(branchId, NOTE_TYPE, fyId, null).number();
        PurchaseDebitNote note = new PurchaseDebitNote(goods, new NoteNumber(fyId, docNo, today), totals,
                key, userId, now);
        returns.flush();
        debitNotes.saveAndFlush(note); // the voucher is posted from the saved note
        // Goods returned without naming their bill are taken as bought with input credit.
        boolean inputCredit = goods.getBill() == null || goods.getBill().isInputCredit();
        events.publishEvent(new ReturnNoteEvents.DebitNotePosted(tenantId, branchId, note.getId(), docNo, today,
                supplierId, totals.getTaxable(), totals.getCgst(), totals.getSgst(), totals.getIgst(), BigDecimal.ZERO,
                totals.getGrand(), false, inputCredit));
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.PURCHASE_RETURN, id,
                "Posted purchase return " + goods.getDocNo() + " with debit note " + docNo)
                .before(Map.of("status", "DRAFT"))
                .after(Map.of("status", "POSTED", "debitNote", docNo, "grandTotal", totals.getGrand().toPlainString())));
        return reads.detail(goods);
    }

    /** Gives each line the GST the supplier billed for its batch; returns the new totals of the return. */
    private static NoteTotals tax(PurchaseReturn goods, List<PurchaseReturnRepository.BoughtTax> bought, UUID userId,
            Instant now) {
        Map<UUID, PurchaseReturnRepository.BoughtTax> byLine = bought.stream()
                .collect(Collectors.toMap(PurchaseReturnRepository.BoughtTax::getLineId, Function.identity()));
        BigDecimal taxable = BigDecimal.ZERO;
        BigDecimal cgst = BigDecimal.ZERO;
        BigDecimal sgst = BigDecimal.ZERO;
        BigDecimal igst = BigDecimal.ZERO;
        for (PurchaseReturnLine l : goods.getLines()) {
            PurchaseReturnRepository.BoughtTax b = byLine.get(l.getId());
            if (b == null || b.getGstRate() == null) {
                throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "RETURNS_BATCH_NOT_BOUGHT",
                        l.getItem().getName() + ": there is no posted purchase invoice of this batch from "
                                + goods.getParty().getName() + ", so its GST is unknown.");
            }
            BigDecimal tax = b.getTaxed() ? l.getTaxable().multiply(b.getGstRate()).divide(HUNDRED, 2, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO;
            BigDecimal c = b.getInterState() ? BigDecimal.ZERO : tax.divide(BigDecimal.valueOf(2), 2, RoundingMode.HALF_UP);
            BigDecimal s = b.getInterState() ? BigDecimal.ZERO : tax.subtract(c);
            BigDecimal i = b.getInterState() ? tax : BigDecimal.ZERO;
            l.tax(b.getGstRate(), c, s, i, userId, now);
            taxable = taxable.add(l.getTaxable());
            cgst = cgst.add(c);
            sgst = sgst.add(s);
            igst = igst.add(i);
        }
        return new NoteTotals(taxable, cgst, sgst, igst, BigDecimal.ZERO, BigDecimal.ZERO,
                taxable.add(cgst).add(sgst).add(igst));
    }
}
