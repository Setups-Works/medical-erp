package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.BillingItems;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.inventory.api.SaleStock;
import com.setupsworks.marunthagam.modules.inventory.api.SaleStock.Batch;
import com.setupsworks.marunthagam.modules.inventory.api.StockReservations;
import com.setupsworks.marunthagam.modules.sales.domain.SalesOrder;
import com.setupsworks.marunthagam.modules.sales.domain.SalesOrderStatus;
import com.setupsworks.marunthagam.modules.sales.dto.request.OrderInvoiceLineRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.OrderInvoiceRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.OrderInvoicedResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.PendingOrderPageResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.PendingOrderResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.PickAllocationResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.PickLineResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.PickListResponse;
import com.setupsworks.marunthagam.modules.sales.repository.OrderFulfilmentRepository;
import com.setupsworks.marunthagam.modules.sales.repository.OrderFulfilmentRepository.OrderLine;
import com.setupsworks.marunthagam.modules.sales.repository.OrderFulfilmentRepository.PendingOrder;
import com.setupsworks.marunthagam.modules.sales.repository.SalesOrderRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Order fulfilment (WHS-02): confirmed sales orders with what is still pending, a pick list that suggests batches earliest expiry
 * first and shows the shortfall as a backorder, and an invoice raised from the order for some or all of what is pending (partial
 * fulfilment). Pending on an order line = ordered (and free) less what its live invoice lines hold; an order with nothing pending
 * drops off the list. The invoice is a WHOLESALE sales invoice made and posted by the sales invoice service (stock leaves, GST,
 * ledger), so its rules apply; the order's agreed rate and discount are carried as the invoice discount (never above MRP), the free
 * quantity goes on as a line at 100% discount, and the order's stock reservation is re-made for what is left. Needs
 * sales.order.view for the pending list and sales.order.fulfil for the pick list and the invoice. Builder's rules, confidence C.
 */
@Service
public class OrderFulfilmentService {

    public static final String FULFIL = "sales.order.fulfil";
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final UUID NO_ID = new UUID(0, 0);
    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private final OrderFulfilmentRepository fulfilment;
    private final BillingItems items;
    private final SalesOrderRepository orders;
    private final SaleStock stock;
    private final StockReservations reservations;
    private final SalesInvoiceService invoices;
    private final BranchDirectory branches;
    private final BranchAccess branchAccess;
    private final SettingsFacade settings;
    private final AuditRecorder audit;
    private final Clock clock;

    OrderFulfilmentService(OrderFulfilmentRepository fulfilment, SalesOrderRepository orders, SaleStock stock, StockReservations reservations, SalesInvoiceService invoices, BranchDirectory branches,
            BranchAccess branchAccess, SettingsFacade settings, AuditRecorder audit, Clock clock, BillingItems items) {
        this.items = items;
        this.fulfilment = fulfilment;
        this.orders = orders;
        this.stock = stock;
        this.reservations = reservations;
        this.invoices = invoices;
        this.branches = branches;
        this.branchAccess = branchAccess;
        this.settings = settings;
        this.audit = audit;
        this.clock = clock;
    }

    private LocalDate today() {
        return LocalDate.now(clock.withZone(INDIA));
    }

    private Set<UUID> mine(UUID tenantId) {
        var all = branches.branches(tenantId).stream().map(BranchDirectory.BranchSummary::id).toList();
        return branchAccess.usable(tenantId, TenantContext.userId().orElse(null), all);
    }

    @Transactional(readOnly = true)
    public PendingOrderPageResponse pending(UUID customerId, UUID branchId, String q, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        String search = q == null ? "" : q.trim().replaceAll("\\s+", " ");
        if (!search.isEmpty() && search.length() < 2) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
        }
        Set<UUID> mine = mine(tenantId);
        if (branchId != null && !mine.contains(branchId)) {
            throw new MarunthagamException(ErrorKind.NOT_FOUND, "SALES_ORDER_BRANCH_NOT_FOUND", "This branch doesn't exist.");
        }
        var scope = branchId != null ? Set.of(branchId) : mine;
        LocalDate today = today();
        Page<PendingOrder> found = fulfilment.findPending(tenantId, scope, customerId == null, customerId == null ? NO_ID : customerId,
                search.isEmpty() ? "%" : SearchText.contains(search), Paging.at(page, size));
        List<PendingOrderResponse> rows = found.map(o -> pending(o, today)).getContent();
        long backorder = rows.stream().mapToLong(PendingOrderResponse::pendingLines).sum();
        return new PendingOrderPageResponse(rows, backorder, page, size, found.getTotalElements(), found.getTotalPages());
    }

    private static PendingOrderResponse pending(PendingOrder o, LocalDate today) {
        BigDecimal ordered = o.getOrdered();
        BigDecimal invoiced = o.getInvoiced();
        int pct = ordered.signum() == 0 ? 0 : invoiced.multiply(HUNDRED).divide(ordered, 0, RoundingMode.DOWN).intValue();
        return new PendingOrderResponse(o.getId(), o.getDocNo(), o.getDocDate(), ChronoUnit.DAYS.between(o.getDocDate(), today), o.getBranchId(),
                o.getBranchName(), o.getCustomerName(), o.getLines(), o.getPendingLines(), qty(ordered), qty(invoiced), qty(ordered.subtract(invoiced)), pct,
                invoiced.signum() == 0 ? "NOT_STARTED" : "PARTIAL", o.getVersion());
    }

    @Transactional(readOnly = true)
    public PickListResponse pickList(UUID orderId) {
        UUID tenantId = TenantContext.requireTenantId();
        SalesOrder order = order(tenantId, orderId, false);
        List<OrderLine> lines = fulfilment.findLines(tenantId, orderId);
        List<UUID> itemIds = lines.stream().filter(l -> pendingOf(l).signum() > 0).map(OrderLine::getItemId).distinct().toList();
        Map<UUID, List<Batch>> byItem = itemIds.isEmpty() ? Map.of() : stock.sellable(tenantId, order.getBranchId(), itemIds, lastBlocked()).stream().collect(Collectors.groupingBy(Batch::itemId));
        Map<UUID, String> racks = items.racks(tenantId, order.getBranchId(), itemIds);
        List<PickLineResponse> out = new ArrayList<>();
        boolean complete = true;
        for (OrderLine l : lines) {
            BigDecimal pending = pendingOf(l);
            if (pending.signum() <= 0) {
                continue;
            }
            BigDecimal left = pending;
            List<PickAllocationResponse> alloc = new ArrayList<>();
            for (Batch b : byItem.getOrDefault(l.getItemId(), List.of())) {
                if (left.signum() <= 0) {
                    break;
                }
                BigDecimal take = left.min(b.onHandQty());
                if (take.signum() > 0) {
                    alloc.add(new PickAllocationResponse(b.id(), b.batchNo(), b.expiryDate(), qty(b.onHandQty()), qty(take)));
                    left = left.subtract(take);
                }
            }
            complete &= left.signum() == 0;
            out.add(new PickLineResponse(l.getId(), l.getLineNo(), l.getItemId(), l.getItemCode(), l.getItemName(), qty(l.getQty().add(l.getFreeQty())), qty(l.getInvoicedQty().add(l.getInvoicedFree())), qty(l.getQty().subtract(l.getInvoicedQty()).max(BigDecimal.ZERO)),
                    qty(l.getFreeQty().subtract(l.getInvoicedFree()).max(BigDecimal.ZERO)), qty(pending), alloc, qty(left), racks.get(l.getItemId())));
        }
        return new PickListResponse(order.getId(), order.getDocNo(), order.getCustomerName(), order.getBranchId(), order.getBranchName(), out, complete);
    }

    /** Raises and posts a wholesale invoice for the given part of the order's pending lines. */
    @Transactional
    public OrderInvoicedResponse invoice(UUID orderId, OrderInvoiceRequest in, UUID idempotencyKey) {
        List<OrderInvoiceLineRequest> requested = in.lines();
        UUID tenantId = TenantContext.requireTenantId();
        SalesOrder order = order(tenantId, orderId, true);
        if (order.getStatus() != SalesOrderStatus.CONFIRMED) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "SALES_ORDER_NOT_CONFIRMED", "Only a confirmed order can be invoiced. This one is " + order.getStatus().name().toLowerCase(Locale.ROOT) + ".");
        }
        if (requested == null || requested.isEmpty()) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_ORDER_INVOICE_LINES_REQUIRED", "Choose at least one line and batch to invoice.").setProperty("field", "lines");
        }
        Map<UUID, OrderLine> byId = fulfilment.findLines(tenantId, orderId).stream().collect(Collectors.toMap(OrderLine::getId, Function.identity()));
        Map<UUID, BigDecimal> paidAsked = new HashMap<>();
        Map<UUID, BigDecimal> freeAsked = new HashMap<>();
        List<UUID> batchIds = requested.stream().map(OrderInvoiceLineRequest::batchId).filter(Objects::nonNull).distinct().toList();
        Map<UUID, Batch> sellable = stock.sellable(tenantId, order.getBranchId(), byId.values().stream().map(OrderLine::getItemId).distinct().toList(), lastBlocked()).stream().collect(Collectors.toMap(Batch::id, Function.identity(), (a, b) -> a));
        List<SalesInvoiceService.CreateLine> lines = new ArrayList<>();
        List<UUID> orderLineByNo = new ArrayList<>();
        List<Boolean> freeByNo = new ArrayList<>();
        for (int i = 0; i < requested.size(); i++) {
            OrderInvoiceLineRequest r = requested.get(i);
            String at = "lines[" + i + "].";
            OrderLine ol = byId.get(r.orderLineId());
            if (ol == null) {
                throw new MarunthagamException(ErrorKind.NOT_FOUND, "SALES_ORDER_LINE_NOT_FOUND", "This line isn't on the order.").setProperty("field", at + "orderLineId");
            }
            Batch batch = r.batchId() == null ? null : sellable.get(r.batchId());
            if (batch == null || !batch.itemId().equals(ol.getItemId())) {
                throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "SALES_ORDER_BATCH_INVALID", "Choose a batch of " + ol.getItemName() + " that is in stock here and not expired.").setProperty("field", at + "batchId");
            }
            BigDecimal paid = number(r.qty(), at + "qty");
            BigDecimal free = number(r.freeQty(), at + "freeQty");
            if (paid.signum() == 0 && free.signum() == 0) {
                throw new MarunthagamException(ErrorKind.INVALID, "SALES_ORDER_QTY_INVALID", "Enter a quantity for " + ol.getItemName() + ".").setProperty("field", at + "qty");
            }
            paidAsked.merge(ol.getId(), paid, BigDecimal::add);
            freeAsked.merge(ol.getId(), free, BigDecimal::add);
            if (paidAsked.get(ol.getId()).compareTo(ol.getQty().subtract(ol.getInvoicedQty())) > 0 || freeAsked.get(ol.getId()).compareTo(ol.getFreeQty().subtract(ol.getInvoicedFree())) > 0) {
                throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "SALES_ORDER_QTY_EXCEEDS_PENDING", "More than is pending on the order for " + ol.getItemName() + ".").setProperty("field", at + "qty");
            }
            if (paid.signum() > 0) {
                lines.add(new SalesInvoiceService.CreateLine(ol.getItemId(), batch.id(), plain(paid), plain(ol.getDiscountPct()), "0", "0", false, ol.getRate()));
                orderLineByNo.add(ol.getId());
                freeByNo.add(false);
            }
            if (free.signum() > 0) {
                lines.add(new SalesInvoiceService.CreateLine(ol.getItemId(), batch.id(), plain(free), "100", "0", "0", false, ol.getRate()));
                orderLineByNo.add(ol.getId());
                freeByNo.add(true);
            }
        }
        var created = invoices.create(new SalesInvoiceService.CreateInvoice(order.getCustomerId(), order.getBranchId(), "WHOLESALE", in.paymentMode(), null, false, null, null, null, null, in.pharmacistId(), lines), idempotencyKey);
        if (created.replayed()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "SALES_ORDER_INVOICE_REPLAYED", "This invoice was already made. Reload the order to see what is left.");
        }
        fulfilment.linkInvoice(tenantId, created.id(), orderId);
        for (int i = 0; i < lines.size(); i++) {
            fulfilment.linkLine(tenantId, created.id(), i + 1, orderLineByNo.get(i), freeByNo.get(i));
        }
        var posted = invoices.post(created.id(), created.version());
        // What is left stays claimed for this order; nothing left releases the claim.
        List<StockReservations.Claim> left = fulfilment.findLines(tenantId, orderId).stream()
                .map(l -> new StockReservations.Claim(l.getItemId(), l.getQty().subtract(l.getInvoicedQty()).max(BigDecimal.ZERO).add(l.getFreeQty().subtract(l.getInvoicedFree()).max(BigDecimal.ZERO)))).filter(c -> c.qty().signum() > 0).toList();
        UUID userId = TenantContext.userId().orElse(null);
        if (left.isEmpty()) {
            reservations.release(tenantId, StockReservations.SALES_ORDER, orderId, "Order fully invoiced", userId);
        } else {
            reservations.reserve(tenantId, order.getBranchId(), StockReservations.SALES_ORDER, orderId, order.getDocNo(), left, userId);
        }
        BigDecimal remaining = left.stream().map(StockReservations.Claim::qty).reduce(BigDecimal.ZERO, BigDecimal::add);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SALES_ORDER, orderId, "Invoiced " + posted.docNo() + " from order " + order.getDocNo() + (left.isEmpty() ? " (fully fulfilled)" : ", " + qty(remaining) + " still pending")));
        return new OrderInvoicedResponse(created.id(), posted.docNo(), posted.totals() == null ? null : posted.totals().net(), qty(remaining), left.isEmpty());
    }

    /** An invoice made earlier from this order, for a retried request. */
    OrderInvoicedResponse made(UUID tenantId, UUID orderId, UUID invoiceId) {
        var invoice = invoices.get(invoiceId);
        BigDecimal left = fulfilment.findLines(tenantId, orderId).stream().map(OrderFulfilmentService::pendingOf).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new OrderInvoicedResponse(invoiceId, invoice.docNo(), invoice.totals() == null ? null : invoice.totals().net(), qty(left), left.signum() == 0);
    }

    /** What an order line still has pending, and the batches that can cover the medicine here, earliest expiry first. */
    record Open(BigDecimal qty, BigDecimal freeQty, List<Batch> batches) {
    }

    /** By order line, for the invoice raised from delivery challans. Checks the order is one of the person's branches. */
    Map<UUID, Open> open(UUID tenantId, UUID orderId) {
        SalesOrder order = order(tenantId, orderId, false);
        List<OrderLine> lines = fulfilment.findLines(tenantId, orderId);
        Map<UUID, List<Batch>> byItem = lines.isEmpty() ? Map.of() : stock.sellable(tenantId, order.getBranchId(), lines.stream().map(OrderLine::getItemId).distinct().toList(), lastBlocked()).stream()
                .collect(Collectors.groupingBy(Batch::itemId));
        return lines.stream().collect(Collectors.toMap(OrderLine::getId, l -> new Open(l.getQty().subtract(l.getInvoicedQty()).max(BigDecimal.ZERO), l.getFreeQty().subtract(l.getInvoicedFree()).max(BigDecimal.ZERO),
                byItem.getOrDefault(l.getItemId(), List.of()))));
    }

    // ------------------------------------------------------------------ helpers

    private SalesOrder order(UUID tenantId, UUID id, boolean forUpdate) {
        return (forUpdate ? orders.findForUpdate(tenantId, id) : orders.findByTenantIdAndId(tenantId, id))
                .filter(o -> mine(tenantId).contains(o.getBranchId()))
                .orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND, "SALES_ORDER_NOT_FOUND", "This sales order doesn't exist."));
    }

    private static BigDecimal pendingOf(OrderLine l) {
        return l.getQty().add(l.getFreeQty()).subtract(l.getInvoicedQty()).subtract(l.getInvoicedFree()).max(BigDecimal.ZERO);
    }

    private LocalDate lastBlocked() {
        return today().minusDays(1).plusDays(settings.number("stock.expiry_block_days"));
    }

    static BigDecimal number(String text, String field) {
        if (text == null || text.isBlank()) {
            return BigDecimal.ZERO;
        }
        BigDecimal v;
        try {
            v = new BigDecimal(text.trim());
        } catch (NumberFormatException e) {
            v = null;
        }
        if (v == null || v.signum() < 0 || v.scale() > 3 || v.compareTo(new BigDecimal("99999")) > 0) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_ORDER_QTY_INVALID", "Enter a quantity of 0 or more with up to 3 decimals.").setProperty("field", field);
        }
        return v;
    }

    private static String plain(BigDecimal v) {
        return v.stripTrailingZeros().toPlainString();
    }

    static String qty(BigDecimal v) {
        return v.setScale(3, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }
}
