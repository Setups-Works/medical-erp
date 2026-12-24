package com.setupsworks.marunthagam.modules.trade.service;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import com.setupsworks.marunthagam.common.crypto.OneTimeTokens;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.party.api.CustomerDues;
import com.setupsworks.marunthagam.modules.payment.api.CustomerOpenInvoices;
import com.setupsworks.marunthagam.modules.sales.api.RetailerOrdering;
import com.setupsworks.marunthagam.modules.trade.domain.TradeMaths;
import com.setupsworks.marunthagam.modules.trade.repository.PortalAccessStore.Row;
import com.setupsworks.marunthagam.modules.trade.repository.TradeConnectionStore;
import com.setupsworks.marunthagam.modules.trade.service.PortalAccessService.Session;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * What a signed-in retailer does on the portal (WHS-10): search at its own rates, order, follow its orders and see what
 * it owes. Everything runs as the distributor's business through {@link DistributorGateway}, always for the customer of
 * the session and never for one named in a request. An order is a draft in Retailer orders; {@code sales} audits it.
 *
 * <p>Not {@code @Transactional}: the business is set per call and RLS takes it when a connection is opened.
 */
@Service
public class PortalOrderService {

    private static final Logger LOG = LoggerFactory.getLogger(PortalOrderService.class);
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    private static final Pattern QTY = Pattern.compile("^(0|[1-9][0-9]{0,4})(\\.[0-9]{1,3})?$");
    private static final String DRAFT = "DRAFT";

    private final DistributorGateway gateway;
    private final RetailerOrdering ordering;
    private final CustomerDues dues;
    private final CustomerOpenInvoices invoices;
    private final TradeProperties properties;
    private final Clock clock;

    PortalOrderService(DistributorGateway gateway, RetailerOrdering ordering, CustomerDues dues, CustomerOpenInvoices invoices,
            TradeProperties properties, Clock clock) {
        this.gateway = gateway;
        this.ordering = ordering;
        this.dues = dues;
        this.invoices = invoices;
        this.properties = properties;
        this.clock = clock;
    }

    @Schema(name = "PortalMe")
    public record Me(String distributorName, String shopName, String shopCode, int maxLines) {
    }

    @Schema(name = "PortalItem", description = "Money before GST as decimal text. rate empty: ask the distributor. stockQty empty: only inStock is shown")
    public record Item(UUID itemId, String code, String name, String packLabel, String manufacturer, String gstRate, String rate,
            String discountPct, String discountName, String netRate, String freeScheme, String stockQty, boolean inStock) {
    }

    @Schema(name = "PortalItems", description = "offers: bill-value schemes in words, settled on the invoice")
    public record Items(List<Item> items, List<String> offers) {
    }

    public record AskLine(UUID itemId, String qty) {
    }

    @Schema(name = "PortalQuoteLine", description = "problem: NO_RATE")
    public record QuoteLine(Item item, String qty, String freeQty, String amount, boolean shortOfStock, String problem) {
    }

    @Schema(name = "PortalQuote", description = "The price now. Send quoteRef with the order: if anything changed since, the order is refused")
    public record Quote(String quoteRef, List<QuoteLine> lines, String total, List<String> offers) {
    }

    public record NewOrder(LocalDate expectedDate, String notes, String quoteRef, List<AskLine> lines) {
    }

    @Schema(name = "PortalOrderLine")
    public record OrderLine(String code, String name, String qty, String freeQty, String rate, String discountPct, String amount) {
    }

    @Schema(name = "PortalOrder", description = "status: SENT (waiting for the distributor), CONFIRMED or CANCELLED. canWithdraw: placed here and not answered yet")
    public record Order(UUID id, String orderNo, LocalDate orderDate, LocalDate expectedDate, String status, boolean canWithdraw,
            String notes, String reason, String total, int lineCount, List<OrderLine> lines) {
    }

    @Schema(name = "PortalOrderPage")
    public record OrderPage(List<Order> items, int page, int size, long totalItems, int totalPages) {
    }

    @Schema(name = "PortalBill")
    public record Bill(String invoiceNo, LocalDate invoiceDate, LocalDate dueDate, String open, boolean overdue) {
    }

    @Schema(name = "PortalOutstanding", description = "What the retailer owes now. bills: invoices still open, oldest due first; opening balances are only in the total")
    public record Outstanding(String outstanding, String overdue, List<Bill> bills) {
    }

    public Me me(Session s) {
        return new Me(s.distributorName(), s.shopName(), s.access().shopCode(), properties.maxLines());
    }

    public Items items(Session s, String text) {
        String q = text == null ? "" : text.trim().replaceAll("\\s+", " ");
        if (q.length() < TradeCatalogueService.MIN_SEARCH) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TRADE_SEARCH_TOO_SHORT",
                    "Type at least " + TradeCatalogueService.MIN_SEARCH + " letters to search.");
        }
        DistributorGateway.Offers found = gateway.search(link(s), q, properties.searchLimit());
        return new Items(found.lines().stream().map(PortalOrderService::item).toList(), found.schemes());
    }

    public Quote quote(Session s, List<AskLine> lines) {
        return priced(s, lines).view();
    }

    /** Repeating the key returns the first order. */
    public Order place(Session s, NewOrder cmd, UUID key) {
        if (key == null) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "COMMON_IDEMPOTENCY_KEY_REQUIRED", "Send an Idempotency-Key with the order.");
        }
        // The key is the retailer's own choice, so another customer's key must never find an order here.
        UUID own = UUID.nameUUIDFromBytes((s.access().id() + ":" + key).getBytes(StandardCharsets.UTF_8));
        UUID earlier = as(s, () -> ordering.placed(own)).map(RetailerOrdering.Placed::id).orElse(null);
        if (earlier != null) {
            return order(s, earlier);
        }
        if (cmd.expectedDate() != null && cmd.expectedDate().isBefore(LocalDate.now(clock.withZone(INDIA)))) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PORTAL_DATE_PAST", "Choose today or a later date.").setProperty("field", "expectedDate");
        }
        Priced now = priced(s, cmd.lines());
        if (now.view().lines().stream().anyMatch(l -> l.problem() != null) || !now.view().quoteRef().equals(cmd.quoteRef())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "TRADE_RATE_CHANGED",
                    "A rate, scheme or medicine changed since you looked. Check the new prices and order again.");
        }
        Row a = s.access();
        String notes = cmd.notes() == null || cmd.notes().isBlank() ? null : cmd.notes().trim();
        try {
            return order(s, as(s, () -> ordering.place(RetailerOrdering.PORTAL, a.branchId(), a.customerId(), cmd.expectedDate(),
                    notes, now.lines(), own)).id());
        } catch (MarunthagamException e) {
            // The reason is the distributor's own set-up (a number series, the books): not for the retailer.
            LOG.warn("A portal order for access {} failed: {}", a.id(), e.code());
            throw DistributorGateway.notReady(s.distributorName());
        }
    }

    public OrderPage orders(Session s, int page, int size) {
        RetailerOrdering.OrderPage p = as(s, () -> ordering.orders(s.access().customerId(), page, size));
        return new OrderPage(p.items().stream().map(PortalOrderService::order).toList(), page, size, p.totalItems(),
                (int) ((p.totalItems() + size - 1) / size));
    }

    public Order order(Session s, UUID id) {
        return order(find(s, id));
    }

    public Order withdraw(Session s, UUID id, String reason) {
        RetailerOrdering.OrderView o = find(s, id);
        if (!canWithdraw(o) || !as(s, () -> ordering.withdraw(id, reason.trim()))) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PORTAL_ORDER_ANSWERED",
                    s.distributorName() + " has already answered this order. Call them to change it.");
        }
        return order(s, id);
    }

    public Outstanding outstanding(Session s) {
        LocalDate today = LocalDate.now(clock.withZone(INDIA));
        Row a = s.access();
        CustomerDues.Dues d = as(s, () -> dues.of(a.tenantId(), a.customerId()));
        List<CustomerOpenInvoices.Open> open = as(s, () -> invoices.openInvoices(a.tenantId(), a.customerId()));
        return new Outstanding(TradeMaths.money(d.outstanding()), TradeMaths.money(d.overdue()), open.stream()
                .map(i -> new Bill(i.docNo(), i.docDate(), i.dueDate(), TradeMaths.money(i.open()),
                        i.dueDate() != null && i.dueDate().isBefore(today))).toList());
    }

    // ------------------------------------------------------------------ helpers

    private record Priced(Quote view, List<RetailerOrdering.Line> lines) {
    }

    private Priced priced(Session s, List<AskLine> asked) {
        Map<UUID, BigDecimal> qty = quantities(asked);
        DistributorGateway.Offers offers = gateway.price(link(s), qty);
        Map<UUID, DistributorGateway.Offer> byId = offers.lines().stream()
                .collect(Collectors.toMap(DistributorGateway.Offer::id, Function.identity()));
        List<QuoteLine> views = new ArrayList<>();
        List<RetailerOrdering.Line> lines = new ArrayList<>();
        StringBuilder seen = new StringBuilder();
        BigDecimal total = BigDecimal.ZERO;
        for (Map.Entry<UUID, BigDecimal> e : qty.entrySet()) {
            DistributorGateway.Offer o = byId.get(e.getKey());
            if (o == null) {
                throw new MarunthagamException(HttpStatus.NOT_FOUND, "TRADE_ITEM_NOT_FOUND",
                        "The distributor no longer sells one of these medicines. Remove it and try again.")
                        .setProperty("itemId", e.getKey().toString());
            }
            RetailerOrdering.Quote p = o.price();
            BigDecimal amount = p.rate() == null ? null : TradeMaths.amount(e.getValue(), p.rate(), p.discountPct());
            if (amount != null) {
                total = total.add(amount);
                lines.add(new RetailerOrdering.Line(o.id(), e.getValue(), p.freeQty(), p.rate(), p.discountPct()));
            }
            seen.append(o.id()).append('|').append(TradeMaths.plain(e.getValue())).append('|').append(TradeMaths.plain(p.freeQty()))
                    .append('|').append(TradeMaths.plain(p.rate())).append('|').append(TradeMaths.plain(p.discountPct())).append('\n');
            views.add(new QuoteLine(item(o), TradeMaths.plain(e.getValue()), TradeMaths.plain(p.freeQty()), TradeMaths.money(amount),
                    e.getValue().add(p.freeQty()).compareTo(p.available()) > 0, amount == null ? "NO_RATE" : null));
        }
        return new Priced(new Quote(OneTimeTokens.sha256Hex(seen.toString()), views, TradeMaths.money(total), offers.schemes()), lines);
    }

    private Map<UUID, BigDecimal> quantities(List<AskLine> lines) {
        if (lines == null || lines.isEmpty() || lines.size() > properties.maxLines()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TRADE_ORDER_LINES",
                    "An order has 1 to " + properties.maxLines() + " medicines.").setProperty("field", "lines");
        }
        Map<UUID, BigDecimal> out = new LinkedHashMap<>();
        for (AskLine l : lines) {
            String text = l.qty() == null ? "" : l.qty().trim();
            if (!QTY.matcher(text).matches() || new BigDecimal(text).signum() <= 0) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TRADE_QTY_INVALID",
                        "Enter a quantity above 0 and below 100000, with up to 3 decimals.").setProperty("field", "qty");
            }
            if (out.put(l.itemId(), new BigDecimal(text)) != null) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TRADE_ITEM_TWICE", "A medicine is in the order twice.").setProperty("field", "lines");
            }
        }
        return out;
    }

    private RetailerOrdering.OrderView find(Session s, UUID id) {
        return as(s, () -> ordering.order(s.access().customerId(), id)).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "PORTAL_ORDER_NOT_FOUND", "This order doesn't exist."));
    }

    private static <T> T as(Session s, java.util.function.Supplier<T> work) {
        return OtherBusiness.call(s.access().tenantId(), work);
    }

    /** The session as a link, so the portal sees exactly what a linked retailer on Marunthagam would. */
    private static TradeConnectionStore.Row link(Session s) {
        Row a = s.access();
        return new TradeConnectionStore.Row(a.id(), a.tenantId(), a.branchId(), a.customerId(), s.distributorName(), a.showStockQty(),
                a.status(), null, null, s.shopName(), null, null, null, null, a.version());
    }

    private static Item item(DistributorGateway.Offer o) {
        RetailerOrdering.Quote p = o.price();
        return new Item(o.id(), o.code(), o.item().name(), o.item().packLabel(), o.item().manufacturerName(), TradeMaths.plain(o.gstRate()),
                TradeMaths.money(p.rate()), TradeMaths.plain(p.discountPct()), p.discountName(),
                p.rate() == null ? null : TradeMaths.money(TradeMaths.netRate(p.rate(), p.discountPct())), p.freeScheme(),
                TradeMaths.plain(o.stockQty()), o.inStock());
    }

    private static boolean canWithdraw(RetailerOrdering.OrderView o) {
        return RetailerOrdering.PORTAL.equals(o.source()) && DRAFT.equals(o.status());
    }

    private static Order order(RetailerOrdering.OrderView o) {
        return new Order(o.id(), o.docNo(), o.docDate(), o.expectedDate(), DRAFT.equals(o.status()) ? "SENT" : o.status(), canWithdraw(o),
                o.notes(), o.cancelReason(), TradeMaths.money(o.total()), o.lineCount(), o.lines().stream().map(l -> new OrderLine(
                        l.itemCode(), l.itemName(), TradeMaths.plain(l.qty()), TradeMaths.plain(l.freeQty()), TradeMaths.money(l.rate()),
                        TradeMaths.plain(l.discountPct()), TradeMaths.money(l.amount()))).toList());
    }
}
