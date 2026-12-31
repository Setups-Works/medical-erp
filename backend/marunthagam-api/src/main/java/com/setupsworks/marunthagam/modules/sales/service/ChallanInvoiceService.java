package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.inventory.api.SaleStock.Batch;
import com.setupsworks.marunthagam.modules.sales.dto.request.OrderInvoiceLineRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.OrderInvoiceRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.OrderInvoicedResponse;
import com.setupsworks.marunthagam.modules.sales.repository.DeliveryChallanStore;
import com.setupsworks.marunthagam.modules.sales.repository.DeliveryChallanStore.Header;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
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

    @Schema(name = "ChallanInvoiceChoice")
    public record Choice(UUID id, String docNo, LocalDate docDate, String status, int lineCount, boolean chosen) {
    }

    @Schema(name = "ChallanInvoiceBatch")
    public record PlanBatch(UUID batchId, String batchNo, LocalDate expiryDate, String onHand, String qty, String freeQty) {
    }

    @Schema(name = "ChallanInvoicePlanLine")
    public record PlanLine(UUID orderLineId, UUID itemId, String itemCode, String itemName, String qty, String freeQty,
            List<PlanBatch> batches, String shortfall, String overOrder) {
    }

    @Schema(name = "ChallanInvoicePlan")
    public record Plan(UUID orderId, String orderNo, String customerName, String branchName, List<Choice> challans,
            List<PlanLine> lines, boolean ready) {
    }

    private record Sent(UUID orderLineId, UUID itemId, String itemCode, String itemName, BigDecimal qty, BigDecimal freeQty) {
        Sent plus(DeliveryChallanStore.Line l) {
            return new Sent(orderLineId, itemId, itemCode, itemName, qty.add(l.qty()), freeQty.add(l.freeQty()));
        }
    }

    private final DeliveryChallanStore store;
    private final OrderFulfilmentService fulfilment;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    ChallanInvoiceService(DeliveryChallanStore store, OrderFulfilmentService fulfilment, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.store = store;
        this.fulfilment = fulfilment;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Plan plan(UUID id, List<UUID> challanIds) {
        permissions.require(OrderFulfilmentService.FULFIL);
        UUID tenantId = TenantContext.requireTenantId();
        Header first = find(tenantId, id, false);
        Map<UUID, OrderFulfilmentService.Open> open = fulfilment.open(tenantId, first.orderId());
        List<Header> chosen = check(challans(tenantId, challanIds == null || challanIds.isEmpty() ? List.of(id) : challanIds, false));
        if (!chosen.getFirst().orderId().equals(first.orderId())) {
            throw mixed();
        }
        List<UUID> chosenIds = chosen.stream().map(Header::id).toList();
        List<Choice> choices = store.billable(tenantId, first.orderId()).stream()
                .map(h -> new Choice(h.id(), h.docNo(), h.docDate(), h.status(), h.lineCount(), chosenIds.contains(h.id()))).toList();
        // Two order lines may be the same medicine: they share what each batch holds.
        Map<UUID, BigDecimal> onHand = new HashMap<>();
        List<PlanLine> lines = new ArrayList<>();
        boolean ready = true;
        for (Sent s : sent(tenantId, chosen).values()) {
            OrderFulfilmentService.Open o = open.get(s.orderLineId());
            BigDecimal paidLeft = s.qty();
            BigDecimal freeLeft = s.freeQty();
            List<PlanBatch> batches = new ArrayList<>();
            for (Batch b : o == null ? List.<Batch>of() : o.batches()) {
                BigDecimal here = onHand.getOrDefault(b.id(), b.onHandQty());
                BigDecimal paid = paidLeft.min(here).max(BigDecimal.ZERO);
                BigDecimal free = freeLeft.min(here.subtract(paid)).max(BigDecimal.ZERO);
                onHand.put(b.id(), here.subtract(paid).subtract(free));
                paidLeft = paidLeft.subtract(paid);
                freeLeft = freeLeft.subtract(free);
                // Every batch is listed, also with 0, so the one that was really packed can be chosen instead.
                batches.add(new PlanBatch(b.id(), b.batchNo(), b.expiryDate(), qty(b.onHandQty()), qty(paid), qty(free)));
            }
            BigDecimal shortfall = paidLeft.add(freeLeft);
            BigDecimal over = o == null ? s.qty().add(s.freeQty())
                    : s.qty().subtract(o.qty()).max(BigDecimal.ZERO).add(s.freeQty().subtract(o.freeQty()).max(BigDecimal.ZERO));
            ready &= shortfall.signum() == 0 && over.signum() == 0;
            lines.add(new PlanLine(s.orderLineId(), s.itemId(), s.itemCode(), s.itemName(), qty(s.qty()), qty(s.freeQty()), batches, qty(shortfall), qty(over)));
        }
        return new Plan(first.orderId(), first.orderNo(), first.customerName(), first.branchName(), choices, lines, ready);
    }

    @Transactional
    public OrderInvoicedResponse invoice(List<UUID> challanIds, UUID pharmacistId, String paymentMode, List<OrderInvoiceLineRequest> lines, UUID idempotencyKey) {
        permissions.require(OrderFulfilmentService.FULFIL);
        UUID tenantId = TenantContext.requireTenantId();
        if (challanIds == null || challanIds.isEmpty()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_CHALLAN_CHOOSE", "Choose at least one challan to invoice.").setProperty("field", "challanIds");
        }
        List<Header> chosen = challans(tenantId, challanIds, true);
        // A retry of a request that already went through: say what it made instead of refusing it.
        UUID billedBy = chosen.getFirst().invoiceId();
        if (idempotencyKey != null && billedBy != null && chosen.stream().allMatch(h -> billedBy.equals(h.invoiceId())) && store.invoiceHasKey(tenantId, billedBy, idempotencyKey)) {
            fulfilment.open(tenantId, chosen.getFirst().orderId());
            return fulfilment.made(tenantId, chosen.getFirst().orderId(), billedBy);
        }
        check(chosen);
        exactly(sent(tenantId, chosen), lines);
        Header first = chosen.getFirst();
        OrderInvoicedResponse made = fulfilment.invoice(first.orderId(), new OrderInvoiceRequest(pharmacistId, paymentMode, lines), idempotencyKey);
        store.markInvoiced(tenantId, chosen.stream().map(Header::id).toList(), made.invoiceId(), TenantContext.userId().orElse(null), clock.instant());
        for (Header h : chosen) {
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.DELIVERY_CHALLAN, h.id(), "Invoiced delivery challan " + h.docNo() + " as " + made.invoiceNo())
                    .after(Map.of("invoiceId", made.invoiceId().toString(), "invoiceNo", made.invoiceNo())));
        }
        return made;
    }

    // ------------------------------------------------------------------ helpers

    /** In id order, so two people billing overlapping challans lock them the same way round. */
    private List<Header> challans(UUID tenantId, List<UUID> ids, boolean forUpdate) {
        return ids.stream().filter(Objects::nonNull).distinct().sorted(Comparator.comparing(UUID::toString)).map(id -> find(tenantId, id, forUpdate)).toList();
    }

    private Header find(UUID tenantId, UUID id, boolean forUpdate) {
        return store.find(tenantId, id, forUpdate).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "SALES_CHALLAN_NOT_FOUND", "This delivery challan doesn't exist."));
    }

    private static List<Header> check(List<Header> chosen) {
        for (Header h : chosen) {
            if (!h.orderId().equals(chosen.getFirst().orderId())) {
                throw mixed();
            }
            if (h.invoiceId() != null) {
                throw new MarunthagamException(HttpStatus.CONFLICT, "SALES_CHALLAN_ALREADY_INVOICED",
                        "Challan " + h.docNo() + " is already invoiced" + (h.invoiceNo() == null ? "." : " as " + h.invoiceNo() + "."));
            }
            if (!"DISPATCHED".equals(h.status()) && !"DELIVERED".equals(h.status())) {
                throw new MarunthagamException(HttpStatus.CONFLICT, "SALES_CHALLAN_NOT_SENT", "Challan " + h.docNo() + " hasn't been dispatched, so it can't be invoiced yet.");
            }
        }
        return chosen;
    }

    private static MarunthagamException mixed() {
        return new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_CHALLAN_ORDER_MIXED", "Choose challans of one order. Each order gets its own invoice.");
    }

    private Map<UUID, Sent> sent(UUID tenantId, List<Header> chosen) {
        Map<UUID, Sent> out = new LinkedHashMap<>();
        for (Header h : chosen) {
            for (DeliveryChallanStore.Line l : store.lines(tenantId, h.id())) {
                Sent start = new Sent(l.orderLineId(), l.itemId(), l.itemCode(), l.itemName(), BigDecimal.ZERO, BigDecimal.ZERO);
                out.put(l.orderLineId(), out.getOrDefault(l.orderLineId(), start).plus(l));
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
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_CHALLAN_INVOICE_QTY_MISMATCH", "A medicine on the invoice isn't on the challans.")
                        .setProperty("field", "lines[" + i + "].orderLineId");
            }
            paid.merge(l.orderLineId(), OrderFulfilmentService.number(l.qty(), "lines[" + i + "].qty"), BigDecimal::add);
            free.merge(l.orderLineId(), OrderFulfilmentService.number(l.freeQty(), "lines[" + i + "].freeQty"), BigDecimal::add);
        }
        for (Sent s : sent.values()) {
            if (paid.getOrDefault(s.orderLineId(), BigDecimal.ZERO).compareTo(s.qty()) != 0 || free.getOrDefault(s.orderLineId(), BigDecimal.ZERO).compareTo(s.freeQty()) != 0) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_CHALLAN_INVOICE_QTY_MISMATCH",
                        s.itemName() + ": the challans carried " + qty(s.qty()) + (s.freeQty().signum() > 0 ? " and " + qty(s.freeQty()) + " free" : "") + ". The batches must add up to exactly that.")
                        .setProperty("field", "lines");
            }
        }
    }

    private static String qty(BigDecimal v) {
        return OrderFulfilmentService.qty(v);
    }
}
