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
import com.setupsworks.meno.modules.audit.api.AuditAction;
import com.setupsworks.meno.modules.audit.api.AuditEntity;
import com.setupsworks.meno.modules.audit.api.AuditEvent;
import com.setupsworks.meno.modules.audit.api.AuditRecorder;
import com.setupsworks.meno.modules.inventory.api.ReturnStock;
import com.setupsworks.meno.modules.returns.api.ReturnNoteEvents;
import com.setupsworks.meno.modules.returns.domain.ReturnPostingRules;
import com.setupsworks.meno.modules.returns.repository.PurchaseReturnWriteStore;
import com.setupsworks.meno.modules.returns.repository.ReturnPostingStore;
import com.setupsworks.meno.modules.returns.service.PurchaseReturnService.ReturnDetail;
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
 * Posts a draft purchase return (RET-03, RET-04) in one transaction: the goods leave their batches and the debit
 * note is raised against the purchase invoice that billed them, with that invoice's GST rate. A return can't send
 * back more than the invoice billed (free goods are not debited) or debit more per unit than it charged.
 */
@Service
public class PurchaseReturnPostingService {

    static final String DOC_TYPE = "DN";
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    private final ReturnPostingStore store;
    private final PurchaseReturnWriteStore writes;
    private final PurchaseReturnService reads;
    private final ReturnBranches branches;
    private final BranchFiscalYear years;
    private final NumberSeriesFacade numbers;
    private final PermissionChecker permissions;
    private final ReturnStock stock;
    private final AuditRecorder audit;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    PurchaseReturnPostingService(ReturnPostingStore store, PurchaseReturnWriteStore writes,
            PurchaseReturnService reads, ReturnBranches branches, BranchFiscalYear years, NumberSeriesFacade numbers,
            PermissionChecker permissions, ReturnStock stock, AuditRecorder audit, ApplicationEventPublisher events,
            Clock clock) {
        this.store = store;
        this.writes = writes;
        this.reads = reads;
        this.branches = branches;
        this.years = years;
        this.numbers = numbers;
        this.permissions = permissions;
        this.stock = stock;
        this.audit = audit;
        this.events = events;
        this.clock = clock;
    }

    /** A drafted line matched to what the chosen invoice billed of its batch. */
    private record Matched(ReturnPostingStore.DraftPurchaseLine line, ReturnPostingStore.Billed billed) {
    }

    @Transactional
    public ReturnDetail post(UUID id, String ifMatch, UUID key) {
        permissions.require(PurchaseReturnDraftService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        if (!writes.lock(tenantId, id)) {
            throw PurchaseReturnService.notFound();
        }
        ReturnDetail before = reads.read(tenantId, id);
        Set<UUID> usable = branches.usable(tenantId).stream().map(BranchSummary::id).collect(Collectors.toSet());
        if (!usable.contains(before.branchId())) {
            throw PurchaseReturnService.notFound();
        }
        if ("POSTED".equals(before.status()) && key != null
                && store.purchaseReturnPostedWithKey(tenantId, id, key)) {
            return before;
        }
        if (Versions.fromIfMatch(ifMatch) != before.version()) {
            throw new MenoException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
        if (!"DRAFT".equals(before.status())) {
            throw new MenoException(HttpStatus.CONFLICT, "RETURNS_NOT_POSTABLE", "Only a draft return can be posted.");
        }

        UUID invoiceId = before.invoice() == null ? null : before.invoice().id();
        List<Matched> matched = match(tenantId, before, store.purchaseLines(tenantId, id), invoiceId);
        UUID billedOn = matched.get(0).billed().invoiceId();
        LocalDate today = LocalDate.now(clock.withZone(INDIA));
        Instant now = clock.instant();

        List<ReturnPostingStore.Amounts> amounts = new ArrayList<>();
        List<ReturnStock.Line> out = new ArrayList<>();
        for (Matched m : matched) {
            BigDecimal taxable = m.line().qty().multiply(m.line().rate()).setScale(4, RoundingMode.HALF_UP);
            ReturnPostingRules.Tax tax = ReturnPostingRules.tax(taxable, m.billed().gstRate(), m.billed().interState());
            amounts.add(new ReturnPostingStore.Amounts(taxable, tax.cgst(), tax.sgst(), tax.igst(), BigDecimal.ZERO,
                    BigDecimal.ZERO, taxable.add(tax.cgst()).add(tax.sgst()).add(tax.igst())));
            out.add(new ReturnStock.Line(m.line().id(), m.line().batchId(), m.line().qty()));
        }
        ReturnPostingStore.Amounts total = total(amounts);

        UUID fyId = years.on(before.branchId(), today)
                .orElseThrow(() -> refuse("RETURNS_NO_FINANCIAL_YEAR",
                        "There is no financial year for today's date. Ask the owner to set up the books."))
                .id();
        String docNo = numbers.next(before.branchId(), DOC_TYPE, fyId, null).number();
        UUID noteId = Uuids.v7();

        stock.sendBack(tenantId, before.branchId(), id, out, userId);
        for (int i = 0; i < matched.size(); i++) {
            store.purchaseLineAmounts(tenantId, matched.get(i).line().id(), matched.get(i).billed().gstRate(),
                    amounts.get(i), userId, now);
        }
        store.markPurchaseReturnPosted(tenantId, id, billedOn, total, userId, now);
        store.insertDebitNote(new ReturnPostingStore.Note(noteId, tenantId, before.branchId(), fyId, docNo, today,
                before.supplier().id(), null, null, id, billedOn, null, true, "Purchase return " + before.docNo(),
                total, key, userId, now));
        events.publishEvent(new ReturnNoteEvents.DebitNotePosted(tenantId, before.branchId(), noteId, docNo, today,
                before.supplier().id(), total.taxable(), total.cgst(), total.sgst(), total.igst(), total.roundOff(),
                total.grand(), false));

        ReturnDetail after = reads.read(tenantId, id);
        Map<String, Object> was = new LinkedHashMap<>();
        was.put("status", "DRAFT");
        Map<String, Object> is = new LinkedHashMap<>();
        is.put("status", "POSTED");
        is.put("debitNote", docNo);
        is.put("total", total.grand().toPlainString());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.PURCHASE_RETURN, id,
                "Posted purchase return " + before.docNo() + " with debit note " + docNo).before(was).after(is));
        return after;
    }

    /**
     * One invoice must cover the whole return, because a debit note names one invoice: the newest posted invoice of
     * the supplier that billed every batch in at least the quantity still to be returned.
     */
    private List<Matched> match(UUID tenantId, ReturnDetail r, List<ReturnPostingStore.DraftPurchaseLine> lines,
            UUID wanted) {
        List<List<ReturnPostingStore.Billed>> billed = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            List<ReturnPostingStore.Billed> found = store.billed(tenantId, r.branchId(), r.supplier().id(),
                    lines.get(i).batchId()).stream()
                    .filter(b -> wanted == null || b.invoiceId().equals(wanted)).toList();
            if (found.isEmpty()) {
                throw refuse("RETURNS_PURCHASE_NOT_BILLED", "Batch " + r.lines().get(i).batchNo()
                        + " isn't on a posted purchase invoice from " + r.supplier().name() + ".");
            }
            billed.add(found);
        }
        for (ReturnPostingStore.Billed candidate : billed.get(0)) {
            List<Matched> out = new ArrayList<>();
            for (int i = 0; i < lines.size(); i++) {
                ReturnPostingStore.DraftPurchaseLine line = lines.get(i);
                billed.get(i).stream().filter(b -> b.invoiceId().equals(candidate.invoiceId()))
                        .filter(b -> line.qty().compareTo(b.billedQty().subtract(b.returnedQty())) <= 0).findFirst()
                        .ifPresent(b -> out.add(new Matched(line, b)));
            }
            if (out.size() == lines.size()) {
                checkPrices(r, out);
                return out;
            }
        }
        for (int i = 0; i < lines.size(); i++) {
            BigDecimal most = billed.get(i).stream().map(b -> b.billedQty().subtract(b.returnedQty()))
                    .reduce(BigDecimal.ZERO, BigDecimal::max);
            if (lines.get(i).qty().compareTo(most) > 0) {
                throw refuse("RETURNS_PURCHASE_QTY_EXCEEDS_BILLED", "Batch " + r.lines().get(i).batchNo()
                        + ": one invoice has only " + most.stripTrailingZeros().toPlainString()
                        + " billed and not yet returned. Free quantity can't be debited.");
            }
        }
        throw refuse("RETURNS_PURCHASE_SPLIT_INVOICES",
                "These batches came on different invoices. Make one return for each invoice.");
    }

    private static void checkPrices(ReturnDetail r, List<Matched> matched) {
        for (int i = 0; i < matched.size(); i++) {
            Matched m = matched.get(i);
            BigDecimal most = ReturnPostingRules.billedUnitPrice(m.billed().taxable(), m.billed().billedQty());
            if (m.line().rate().compareTo(most) > 0) {
                throw refuse("RETURNS_PURCHASE_RATE_ABOVE_INVOICE", "Batch " + r.lines().get(i).batchNo()
                        + " was billed at " + most.setScale(2, RoundingMode.HALF_UP).toPlainString()
                        + " a unit. The return can't be priced higher. Cancel it and enter that price or less.");
            }
        }
    }

    private static ReturnPostingStore.Amounts total(List<ReturnPostingStore.Amounts> lines) {
        BigDecimal taxable = sum(lines, ReturnPostingStore.Amounts::taxable);
        BigDecimal cgst = sum(lines, ReturnPostingStore.Amounts::cgst);
        BigDecimal sgst = sum(lines, ReturnPostingStore.Amounts::sgst);
        BigDecimal igst = sum(lines, ReturnPostingStore.Amounts::igst);
        BigDecimal exact = sum(lines, ReturnPostingStore.Amounts::grand);
        BigDecimal grand = exact.setScale(2, RoundingMode.HALF_UP);
        return new ReturnPostingStore.Amounts(taxable, cgst, sgst, igst, BigDecimal.ZERO, grand.subtract(exact), grand);
    }

    private static BigDecimal sum(List<ReturnPostingStore.Amounts> lines,
            Function<ReturnPostingStore.Amounts, BigDecimal> part) {
        return lines.stream().map(part).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static MenoException refuse(String code, String message) {
        return new MenoException(HttpStatus.UNPROCESSABLE_ENTITY, code, message);
    }
}
