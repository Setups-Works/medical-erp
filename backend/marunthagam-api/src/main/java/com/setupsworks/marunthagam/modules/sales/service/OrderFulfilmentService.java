package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.BillingItems;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.inventory.api.SaleStock;
import com.setupsworks.marunthagam.modules.inventory.api.SaleStock.Batch;
import com.setupsworks.marunthagam.modules.inventory.api.StockReservations;
import com.setupsworks.marunthagam.modules.sales.repository.OrderFulfilmentStore;
import com.setupsworks.marunthagam.modules.sales.repository.OrderFulfilmentStore.Line;
import com.setupsworks.marunthagam.modules.sales.repository.SalesOrderStore;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.SettingsFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.http.HttpStatus;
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

    public static final String VIEW = SalesOrderService.VIEW;
    public static final String FULFIL = "sales.order.fulfil";
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final BigDecimal HUNDRED = new BigDecimal("100");

    @Schema(name = "PendingOrderRow")
    public record PendingRow(UUID id, String docNo, LocalDate docDate, long ageDays, UUID branchId, String branchName, String customerName, long lines, long pendingLines, String ordered, String invoiced,
            String pending, int fulfilledPct, String status, long version) {
    }

    @Schema(name = "PendingOrderPage")
    public record PendingPage(List<PendingRow> items, long backorderLines, int page, int size, long totalItems, int totalPages) {
    }

    @Schema(name = "PickAllocation")
    public record Allocation(UUID batchId, String batchNo, LocalDate expiryDate, String onHand, String take) {
    }

    @Schema(name = "PickLine")
    public record PickLine(UUID orderLineId, int lineNo, UUID itemId, String itemCode, String itemName, String ordered, String invoiced, String pendingQty, String pendingFree, String pending,
            List<Allocation> allocations, String shortfall, String rack) {
    }

    @Schema(name = "PickList")
    public record PickList(UUID orderId, String docNo, String customerName, UUID branchId, String branchName, List<PickLine> lines, boolean complete) {
    }

    public record InvoiceLine(UUID orderLineId, UUID batchId, String qty, String freeQty) {
    }

    @Schema(name = "OrderInvoiced")
    public record Invoiced(UUID invoiceId, String invoiceNo, String grandTotal, String remaining, boolean fulfilled) {
    }

    private final OrderFulfilmentStore store;
    private final BillingItems items;
    private final SalesOrderStore orders;
    private final SaleStock stock;
    private final StockReservations reservations;
    private final SalesInvoiceService invoices;
    private final BranchDirectory branches;
    private final BranchAccess branchAccess;
    private final SettingsFacade settings;
    private final AuditRecorder audit;
    private final PermissionChecker permissions;
    private final Clock clock;

    OrderFulfilmentService(OrderFulfilmentStore store, SalesOrderStore orders, SaleStock stock, StockReservations reservations, SalesInvoiceService invoices, BranchDirectory branches,
            BranchAccess branchAccess, SettingsFacade settings, AuditRecorder audit, PermissionChecker permissions, Clock clock, BillingItems items) {
        this.items = items;
        this.store = store;
        this.orders = orders;
        this.stock = stock;
        this.reservations = reservations;
        this.invoices = invoices;
        this.branches = branches;
        this.branchAccess = branchAccess;
        this.settings = settings;
        this.audit = audit;
        this.permissions = permissions;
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
    public PendingPage pending(UUID customerId, UUID branchId, String q, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String search = q == null ? "" : q.trim().replaceAll("\\s+", " ");
        if (!search.isEmpty() && search.length() < 2) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_SEARCH_TOO_SHORT", "Type at least 2 letters to search.");
        }
        Set<UUID> mine = mine(tenantId);
        if (branchId != null && !mine.contains(branchId)) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "SALES_ORDER_BRANCH_NOT_FOUND", "This branch doesn't exist.");
        }
        var scope = branchId != null ? Set.of(branchId) : mine;
        String like = search.isEmpty() ? null : "%" + search.toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        long total = store.count(tenantId, scope, customerId, like);
        long offset = (long) page * size;
        LocalDate today = today();
        List<PendingRow> rows = offset >= total ? List.of() : store.page(tenantId, scope, customerId, like, (int) offset, size).stream().map(o -> {
            BigDecimal pend = o.ordered().subtract(o.invoiced());
            int pct = o.ordered().signum() == 0 ? 0 : o.invoiced().multiply(HUNDRED).divide(o.ordered(), 0, RoundingMode.DOWN).intValue();
            return new PendingRow(o.id(), o.docNo(), o.docDate(), java.time.temporal.ChronoUnit.DAYS.between(o.docDate(), today), o.branchId(), o.branchName(), o.customerName(), o.lines(), o.pendingLines(),
                    qty(o.ordered()), qty(o.invoiced()), qty(pend), pct, o.invoiced().signum() == 0 ? "NOT_STARTED" : "PARTIAL", o.version());
        }).toList();
        long backorder = rows.stream().mapToLong(PendingRow::pendingLines).sum();
        return new PendingPage(rows, backorder, page, size, total, (int) ((total + size - 1) / size));
    }

    @Transactional(readOnly = true)
    public PickList pickList(UUID orderId) {
        permissions.require(FULFIL);
        UUID tenantId = TenantContext.requireTenantId();
        SalesOrderStore.Header order = order(tenantId, orderId, false);
        List<Line> lines = store.lines(tenantId, orderId);
        List<UUID> itemIds = lines.stream().filter(l -> pendingOf(l).signum() > 0).map(Line::itemId).distinct().toList();
        Map<UUID, List<Batch>> byItem = itemIds.isEmpty() ? Map.of() : stock.sellable(tenantId, order.branchId(), itemIds, lastBlocked()).stream().collect(Collectors.groupingBy(Batch::itemId));
        Map<UUID, String> racks = items.racks(tenantId, order.branchId(), itemIds);
        List<PickLine> out = new ArrayList<>();
        boolean complete = true;
        for (Line l : lines) {
            BigDecimal pending = pendingOf(l);
            if (pending.signum() <= 0) {
                continue;
            }
            BigDecimal left = pending;
            List<Allocation> alloc = new ArrayList<>();
            for (Batch b : byItem.getOrDefault(l.itemId(), List.of())) {
                if (left.signum() <= 0) {
                    break;
                }
                BigDecimal take = left.min(b.onHandQty());
                if (take.signum() > 0) {
                    alloc.add(new Allocation(b.id(), b.batchNo(), b.expiryDate(), qty(b.onHandQty()), qty(take)));
                    left = left.subtract(take);
                }
            }
            complete &= left.signum() == 0;
            out.add(new PickLine(l.id(), l.lineNo(), l.itemId(), l.itemCode(), l.itemName(), qty(l.qty().add(l.freeQty())), qty(l.invoicedQty().add(l.invoicedFree())), qty(l.qty().subtract(l.invoicedQty()).max(BigDecimal.ZERO)),
                    qty(l.freeQty().subtract(l.invoicedFree()).max(BigDecimal.ZERO)), qty(pending), alloc, qty(left), racks.get(l.itemId())));
        }
        return new PickList(order.id(), order.docNo(), order.customerName(), order.branchId(), order.branchName(), out, complete);
    }

    /** Raises and posts a wholesale invoice for the given part of the order's pending lines. */
    @Transactional
    public Invoiced invoice(UUID orderId, UUID pharmacistId, String paymentMode, List<InvoiceLine> requested, UUID idempotencyKey) {
        permissions.require(FULFIL);
        UUID tenantId = TenantContext.requireTenantId();
        SalesOrderStore.Header order = order(tenantId, orderId, true);
        if (!"CONFIRMED".equals(order.status())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "SALES_ORDER_NOT_CONFIRMED", "Only a confirmed order can be invoiced. This one is " + order.status().toLowerCase(Locale.ROOT) + ".");
        }
        if (requested == null || requested.isEmpty()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_ORDER_INVOICE_LINES_REQUIRED", "Choose at least one line and batch to invoice.").setProperty("field", "lines");
        }
        Map<UUID, Line> byId = store.lines(tenantId, orderId).stream().collect(Collectors.toMap(Line::id, Function.identity()));
        Map<UUID, BigDecimal> paidAsked = new java.util.HashMap<>();
        Map<UUID, BigDecimal> freeAsked = new java.util.HashMap<>();
        List<UUID> batchIds = requested.stream().map(InvoiceLine::batchId).filter(java.util.Objects::nonNull).distinct().toList();
        Map<UUID, Batch> sellable = stock.sellable(tenantId, order.branchId(), byId.values().stream().map(Line::itemId).distinct().toList(), lastBlocked()).stream().collect(Collectors.toMap(Batch::id, Function.identity(), (a, b) -> a));
        List<SalesInvoiceService.CreateLine> lines = new ArrayList<>();
        List<UUID> orderLineByNo = new ArrayList<>();
        List<Boolean> freeByNo = new ArrayList<>();
        for (int i = 0; i < requested.size(); i++) {
            InvoiceLine r = requested.get(i);
            String at = "lines[" + i + "].";
            Line ol = byId.get(r.orderLineId());
            if (ol == null) {
                throw new MarunthagamException(HttpStatus.NOT_FOUND, "SALES_ORDER_LINE_NOT_FOUND", "This line isn't on the order.").setProperty("field", at + "orderLineId");
            }
            Batch batch = r.batchId() == null ? null : sellable.get(r.batchId());
            if (batch == null || !batch.itemId().equals(ol.itemId())) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_ORDER_BATCH_INVALID", "Choose a batch of " + ol.itemName() + " that is in stock here and not expired.").setProperty("field", at + "batchId");
            }
            BigDecimal paid = number(r.qty(), at + "qty");
            BigDecimal free = number(r.freeQty(), at + "freeQty");
            if (paid.signum() == 0 && free.signum() == 0) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_ORDER_QTY_INVALID", "Enter a quantity for " + ol.itemName() + ".").setProperty("field", at + "qty");
            }
            paidAsked.merge(ol.id(), paid, BigDecimal::add);
            freeAsked.merge(ol.id(), free, BigDecimal::add);
            if (paidAsked.get(ol.id()).compareTo(ol.qty().subtract(ol.invoicedQty())) > 0 || freeAsked.get(ol.id()).compareTo(ol.freeQty().subtract(ol.invoicedFree())) > 0) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_ORDER_QTY_EXCEEDS_PENDING", "More than is pending on the order for " + ol.itemName() + ".").setProperty("field", at + "qty");
            }
            if (paid.signum() > 0) {
                lines.add(new SalesInvoiceService.CreateLine(ol.itemId(), batch.id(), plain(paid), plain(ol.discountPct()), "0", "0", false, ol.rate()));
                orderLineByNo.add(ol.id());
                freeByNo.add(false);
            }
            if (free.signum() > 0) {
                lines.add(new SalesInvoiceService.CreateLine(ol.itemId(), batch.id(), plain(free), "100", "0", "0", false, ol.rate()));
                orderLineByNo.add(ol.id());
                freeByNo.add(true);
            }
        }
        var created = invoices.create(new SalesInvoiceService.CreateInvoice(order.customerId(), order.branchId(), "WHOLESALE", paymentMode, null, false, null, null, null, null, pharmacistId, lines), idempotencyKey);
        if (created.replayed()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "SALES_ORDER_INVOICE_REPLAYED", "This invoice was already made. Reload the order to see what is left.");
        }
        store.link(tenantId, created.id(), orderId, orderLineByNo, freeByNo);
        var posted = invoices.post(created.id(), created.version());
        // What is left stays claimed for this order; nothing left releases the claim.
        List<StockReservations.Claim> left = store.lines(tenantId, orderId).stream()
                .map(l -> new StockReservations.Claim(l.itemId(), l.qty().subtract(l.invoicedQty()).max(BigDecimal.ZERO).add(l.freeQty().subtract(l.invoicedFree()).max(BigDecimal.ZERO)))).filter(c -> c.qty().signum() > 0).toList();
        UUID userId = TenantContext.userId().orElse(null);
        if (left.isEmpty()) {
            reservations.release(tenantId, StockReservations.SALES_ORDER, orderId, "Order fully invoiced", userId);
        } else {
            reservations.reserve(tenantId, order.branchId(), StockReservations.SALES_ORDER, orderId, order.docNo(), left, userId);
        }
        BigDecimal remaining = left.stream().map(StockReservations.Claim::qty).reduce(BigDecimal.ZERO, BigDecimal::add);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SALES_ORDER, orderId, "Invoiced " + posted.docNo() + " from order " + order.docNo() + (left.isEmpty() ? " (fully fulfilled)" : ", " + qty(remaining) + " still pending")));
        return new Invoiced(created.id(), posted.docNo(), posted.totals() == null ? null : posted.totals().net(), qty(remaining), left.isEmpty());
    }

    /** An invoice made earlier from this order, for a retried request. */
    Invoiced made(UUID tenantId, UUID orderId, UUID invoiceId) {
        var invoice = invoices.get(invoiceId);
        BigDecimal left = store.lines(tenantId, orderId).stream().map(OrderFulfilmentService::pendingOf).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new Invoiced(invoiceId, invoice.docNo(), invoice.totals() == null ? null : invoice.totals().net(), qty(left), left.signum() == 0);
    }

    /** What an order line still has pending, and the batches that can cover the medicine here, earliest expiry first. */
    record Open(BigDecimal qty, BigDecimal freeQty, List<Batch> batches) {
    }

    /** By order line, for the invoice raised from delivery challans. Checks the order is one of the person's branches. */
    Map<UUID, Open> open(UUID tenantId, UUID orderId) {
        SalesOrderStore.Header order = order(tenantId, orderId, false);
        List<Line> lines = store.lines(tenantId, orderId);
        Map<UUID, List<Batch>> byItem = lines.isEmpty() ? Map.of() : stock.sellable(tenantId, order.branchId(), lines.stream().map(Line::itemId).distinct().toList(), lastBlocked()).stream()
                .collect(Collectors.groupingBy(Batch::itemId));
        return lines.stream().collect(Collectors.toMap(Line::id, l -> new Open(l.qty().subtract(l.invoicedQty()).max(BigDecimal.ZERO), l.freeQty().subtract(l.invoicedFree()).max(BigDecimal.ZERO),
                byItem.getOrDefault(l.itemId(), List.of()))));
    }

    // ------------------------------------------------------------------ helpers

    private SalesOrderStore.Header order(UUID tenantId, UUID id, boolean forUpdate) {
        SalesOrderStore.Header h = orders.find(tenantId, id, forUpdate).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "SALES_ORDER_NOT_FOUND", "This sales order doesn't exist."));
        if (!mine(tenantId).contains(h.branchId())) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "SALES_ORDER_NOT_FOUND", "This sales order doesn't exist.");
        }
        return h;
    }

    private static BigDecimal pendingOf(Line l) {
        return l.qty().add(l.freeQty()).subtract(l.invoicedQty()).subtract(l.invoicedFree()).max(BigDecimal.ZERO);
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
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_ORDER_QTY_INVALID", "Enter a quantity of 0 or more with up to 3 decimals.").setProperty("field", field);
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
