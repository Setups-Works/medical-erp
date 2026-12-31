package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.inventory.api.SaleStock.Batch;
import com.setupsworks.marunthagam.modules.sales.domain.DeliveryChallan;
import com.setupsworks.marunthagam.modules.sales.domain.DeliveryChallanLine;
import com.setupsworks.marunthagam.modules.sales.domain.DeliveryChallanStatus;
import com.setupsworks.marunthagam.modules.sales.domain.SalesInvoice;
import com.setupsworks.marunthagam.modules.sales.dto.request.DeliveryChallanInvoiceRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.OrderInvoiceLineRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.OrderInvoiceRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.ChallanInvoiceBatchResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.ChallanInvoiceChoiceResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.ChallanInvoicePlanLineResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.ChallanInvoicePlanResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.OrderInvoicedResponse;
import com.setupsworks.marunthagam.modules.sales.repository.DeliveryChallanRepository;
import com.setupsworks.marunthagam.modules.sales.repository.SaleReferences;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * One wholesale invoice for the goods one or more delivery challans carried (DOC-01, WHS-02). The challans must be of the
 * same order, already sent (dispatched or delivered) and on no live invoice. The invoice holds exactly what they carried,
 * per order line, paid and free; only the batches are chosen. The invoice itself is made and posted by
 * {@link OrderFulfilmentService}, so the order's agreed rates, what is still pending and the stock rules all apply: goods
 * already invoiced straight from the order are refused here too. Needs sales.order.fulfil.
 */
@Service
public class ChallanInvoiceService {

    private record Sent(UUID orderLineId, UUID itemId, String itemCode, String itemName, BigDecimal qty, BigDecimal freeQty) {
        Sent plus(DeliveryChallanLine l) {
            return new Sent(orderLineId, itemId, itemCode, itemName, qty.add(l.getQty()), freeQty.add(l.getFreeQty()));
        }
    }

    private final DeliveryChallanRepository repository;
    private final SaleReferences references;
    private final OrderFulfilmentService fulfilment;
    private final AuditRecorder audit;
    private final Clock clock;

    ChallanInvoiceService(DeliveryChallanRepository repository, SaleReferences references, OrderFulfilmentService fulfilment, AuditRecorder audit, Clock clock) {
        this.repository = repository;
        this.references = references;
        this.fulfilment = fulfilment;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public ChallanInvoicePlanResponse plan(UUID id, List<UUID> challanIds) {
        UUID tenantId = TenantContext.requireTenantId();
        DeliveryChallan first = find(tenantId, id, false);
        Map<UUID, OrderFulfilmentService.Open> open = fulfilment.open(tenantId, first.getOrderId());
        List<DeliveryChallan> chosen = check(challans(tenantId, challanIds == null || challanIds.isEmpty() ? List.of(id) : challanIds, false));
        if (!chosen.getFirst().getOrderId().equals(first.getOrderId())) {
            throw mixed();
        }
        List<UUID> chosenIds = chosen.stream().map(DeliveryChallan::getId).toList();
        List<ChallanInvoiceChoiceResponse> choices = repository.findBillable(tenantId, first.getOrderId()).stream()
                .map(h -> new ChallanInvoiceChoiceResponse(h.getId(), h.getDocNo(), h.getDocDate(), h.getStatus().name(), h.getLineCount(), chosenIds.contains(h.getId()))).toList();
        // Two order lines may be the same medicine: they share what each batch holds.
        Map<UUID, BigDecimal> onHand = new HashMap<>();
        List<ChallanInvoicePlanLineResponse> lines = new ArrayList<>();
        boolean ready = true;
        for (Sent s : sent(chosen).values()) {
            OrderFulfilmentService.Open o = open.get(s.orderLineId());
            BigDecimal paidLeft = s.qty();
            BigDecimal freeLeft = s.freeQty();
            List<ChallanInvoiceBatchResponse> batches = new ArrayList<>();
            for (Batch b : o == null ? List.<Batch>of() : o.batches()) {
                BigDecimal here = onHand.getOrDefault(b.id(), b.onHandQty());
                BigDecimal paid = paidLeft.min(here).max(BigDecimal.ZERO);
                BigDecimal free = freeLeft.min(here.subtract(paid)).max(BigDecimal.ZERO);
                onHand.put(b.id(), here.subtract(paid).subtract(free));
                paidLeft = paidLeft.subtract(paid);
                freeLeft = freeLeft.subtract(free);
                // Every batch is listed, also with 0, so the one that was really packed can be chosen instead.
                batches.add(new ChallanInvoiceBatchResponse(b.id(), b.batchNo(), b.expiryDate(), qty(b.onHandQty()), qty(paid), qty(free)));
            }
            BigDecimal shortfall = paidLeft.add(freeLeft);
            BigDecimal over = o == null ? s.qty().add(s.freeQty())
                    : s.qty().subtract(o.qty()).max(BigDecimal.ZERO).add(s.freeQty().subtract(o.freeQty()).max(BigDecimal.ZERO));
            ready &= shortfall.signum() == 0 && over.signum() == 0;
            lines.add(new ChallanInvoicePlanLineResponse(s.orderLineId(), s.itemId(), s.itemCode(), s.itemName(), qty(s.qty()), qty(s.freeQty()), batches, qty(shortfall), qty(over)));
        }
        return new ChallanInvoicePlanResponse(first.getOrderId(), first.getOrderNo(), first.getCustomerName(), first.getBranchName(), choices, lines, ready);
    }

    @Transactional
    public OrderInvoicedResponse invoice(DeliveryChallanInvoiceRequest in, UUID idempotencyKey) {
        UUID tenantId = TenantContext.requireTenantId();
        if (in.challanIds() == null || in.challanIds().isEmpty()) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_CHALLAN_CHOOSE", "Choose at least one challan to invoice.").setProperty("field", "challanIds");
        }
        List<DeliveryChallan> chosen = challans(tenantId, in.challanIds(), true);
        // A retry of a request that already went through: say what it made instead of refusing it.
        UUID billedBy = chosen.getFirst().getInvoiceId();
        if (idempotencyKey != null && billedBy != null && chosen.stream().allMatch(h -> billedBy.equals(h.getInvoiceId())) && repository.invoiceHasKey(tenantId, billedBy, idempotencyKey)) {
            fulfilment.open(tenantId, chosen.getFirst().getOrderId());
            return fulfilment.made(tenantId, chosen.getFirst().getOrderId(), billedBy);
        }
        check(chosen);
        List<OrderInvoiceLineRequest> lines = in.lines().stream().map(l -> new OrderInvoiceLineRequest(l.orderLineId(), l.batchId(), l.qty(), l.freeQty())).toList();
        exactly(sent(chosen), lines);
        DeliveryChallan first = chosen.getFirst();
        OrderInvoicedResponse made = fulfilment.invoice(first.getOrderId(), new OrderInvoiceRequest(in.pharmacistId(), in.paymentMode(), lines), idempotencyKey);
        UUID userId = TenantContext.userId().orElse(null);
        Instant now = clock.instant();
        SalesInvoice invoice = references.of(SalesInvoice.class, made.invoiceId());
        for (DeliveryChallan h : chosen) {
            h.billed(invoice, userId, now);
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.DELIVERY_CHALLAN, h.getId(), "Invoiced delivery challan " + h.getDocNo() + " as " + made.invoiceNo())
                    .after(Map.of("invoiceId", made.invoiceId().toString(), "invoiceNo", made.invoiceNo())));
        }
        return made;
    }

    // ------------------------------------------------------------------ helpers

    /** In id order, so two people billing overlapping challans lock them the same way round. */
    private List<DeliveryChallan> challans(UUID tenantId, List<UUID> ids, boolean forUpdate) {
        return ids.stream().filter(Objects::nonNull).distinct().sorted(Comparator.comparing(UUID::toString)).map(id -> find(tenantId, id, forUpdate)).toList();
    }

    private DeliveryChallan find(UUID tenantId, UUID id, boolean forUpdate) {
        return (forUpdate ? repository.findForUpdate(tenantId, id) : repository.findByTenantIdAndId(tenantId, id)).orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND, "SALES_CHALLAN_NOT_FOUND", "This delivery challan doesn't exist."));
    }

    private static List<DeliveryChallan> check(List<DeliveryChallan> chosen) {
        for (DeliveryChallan h : chosen) {
            if (!h.getOrderId().equals(chosen.getFirst().getOrderId())) {
                throw mixed();
            }
            if (h.getInvoiceId() != null) {
                throw new MarunthagamException(ErrorKind.CONFLICT, "SALES_CHALLAN_ALREADY_INVOICED",
                        "Challan " + h.getDocNo() + " is already invoiced" + (h.getInvoiceNo() == null ? "." : " as " + h.getInvoiceNo() + "."));
            }
            if (h.getStatus() != DeliveryChallanStatus.DISPATCHED && h.getStatus() != DeliveryChallanStatus.DELIVERED) {
                throw new MarunthagamException(ErrorKind.CONFLICT, "SALES_CHALLAN_NOT_SENT", "Challan " + h.getDocNo() + " hasn't been dispatched, so it can't be invoiced yet.");
            }
        }
        return chosen;
    }

    private static MarunthagamException mixed() {
        return new MarunthagamException(ErrorKind.RULE_VIOLATION, "SALES_CHALLAN_ORDER_MIXED", "Choose challans of one order. Each order gets its own invoice.");
    }

    private Map<UUID, Sent> sent(List<DeliveryChallan> chosen) {
        Map<UUID, Sent> out = new LinkedHashMap<>();
        for (DeliveryChallan h : chosen) {
            for (DeliveryChallanLine l : h.getLines()) {
                Sent start = new Sent(l.getOrderLineId(), l.getItemId(), l.getItemCode(), l.getItemName(), BigDecimal.ZERO, BigDecimal.ZERO);
                out.put(l.getOrderLineId(), out.getOrDefault(l.getOrderLineId(), start).plus(l));
            }
        }
        return out;
    }

    /** The invoice bills what went out: not less, not more, and nothing that wasn't on the challans. */
    private static void exactly(Map<UUID, Sent> sent, List<OrderInvoiceLineRequest> lines) {
        Map<UUID, BigDecimal> paid = new HashMap<>();
        Map<UUID, BigDecimal> free = new HashMap<>();
        for (int i = 0; lines != null && i < lines.size(); i++) {
            OrderInvoiceLineRequest l = lines.get(i);
            if (!sent.containsKey(l.orderLineId())) {
                throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "SALES_CHALLAN_INVOICE_QTY_MISMATCH", "A medicine on the invoice isn't on the challans.")
                        .setProperty("field", "lines[" + i + "].orderLineId");
            }
            paid.merge(l.orderLineId(), OrderFulfilmentService.number(l.qty(), "lines[" + i + "].qty"), BigDecimal::add);
            free.merge(l.orderLineId(), OrderFulfilmentService.number(l.freeQty(), "lines[" + i + "].freeQty"), BigDecimal::add);
        }
        for (Sent s : sent.values()) {
            if (paid.getOrDefault(s.orderLineId(), BigDecimal.ZERO).compareTo(s.qty()) != 0 || free.getOrDefault(s.orderLineId(), BigDecimal.ZERO).compareTo(s.freeQty()) != 0) {
                throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "SALES_CHALLAN_INVOICE_QTY_MISMATCH",
                        s.itemName() + ": the challans carried " + qty(s.qty()) + (s.freeQty().signum() > 0 ? " and " + qty(s.freeQty()) + " free" : "") + ". The batches must add up to exactly that.")
                        .setProperty("field", "lines");
            }
        }
    }

    private static String qty(BigDecimal v) {
        return OrderFulfilmentService.qty(v);
    }
}
