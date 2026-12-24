package com.setupsworks.marunthagam.modules.trade.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.setupsworks.marunthagam.common.crypto.OneTimeTokens;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.purchase.api.PurchaseOrders;
import com.setupsworks.marunthagam.modules.sales.api.RetailerOrdering;
import com.setupsworks.marunthagam.modules.trade.domain.TradeMaths;
import com.setupsworks.marunthagam.modules.trade.repository.TradeConnectionStore.Row;
import com.setupsworks.marunthagam.modules.trade.repository.TradeItemMapStore;
import com.setupsworks.marunthagam.modules.trade.repository.TradeOrderStore;
import com.setupsworks.marunthagam.modules.trade.repository.TradeOrderStore.Line;
import com.setupsworks.marunthagam.modules.trade.service.DistributorGateway.Offer;
import com.setupsworks.marunthagam.modules.trade.service.DistributorGateway.Offers;
import com.setupsworks.marunthagam.modules.trade.service.TradeCatalogueService.CatalogueItem;
import com.setupsworks.marunthagam.modules.trade.service.TradeCatalogueService.Match;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * An order from a linked distributor (MKT-03): a purchase order here and, once sent, a draft sales order there.
 *
 * <p>Two businesses can't share a transaction, so the steps are separate and each can be repeated: (1) here, the
 * purchase order and this record, WAITING; (2) here, the purchase order is issued (it may first need approval); (3) there,
 * the sales order, keyed by this record's id, and SENT in the same transaction. A failure in 2 or 3 leaves it WAITING and
 * "Send again" picks up where it stopped. The answer (confirmed or cancelled there) comes back through
 * {@link TradeOrderEvents}. Nothing here is {@code @Transactional} around step 3: see {@link DistributorGateway}.
 */
@Service
public class TradeOrderService {

    public static final String VIEW = "purchase.order.view";
    public static final String MANAGE = "purchase.order.manage";
    public static final int NOTES_MAX = 400;
    public static final int REASON_MAX = 200;
    private static final Pattern QTY = Pattern.compile("^(0|[1-9][0-9]{0,4})(\\.[0-9]{1,3})?$");
    private static final Set<String> STATUSES = Set.of("WAITING", "SENT", "ACCEPTED", "REFUSED", "WITHDRAWN");
    private static final Logger LOG = LoggerFactory.getLogger(TradeOrderService.class);

    private final TradeOrderStore store;
    private final TradeItemMapStore maps;
    private final DistributorGateway gateway;
    private final TradeCatalogueService catalogue;
    private final PurchaseOrders purchaseOrders;
    private final RetailerOrdering ordering;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final TradeProperties properties;
    private final TransactionTemplate tx;
    private final Clock clock;

    TradeOrderService(TradeOrderStore store, TradeItemMapStore maps, DistributorGateway gateway,
            TradeCatalogueService catalogue, PurchaseOrders purchaseOrders, RetailerOrdering ordering,
            PermissionChecker permissions, AuditRecorder audit, TradeProperties properties,
            PlatformTransactionManager transactions, Clock clock) {
        this.store = store;
        this.maps = maps;
        this.gateway = gateway;
        this.catalogue = catalogue;
        this.purchaseOrders = purchaseOrders;
        this.ordering = ordering;
        this.permissions = permissions;
        this.audit = audit;
        this.properties = properties;
        this.tx = new TransactionTemplate(transactions);
        this.clock = clock;
    }

    public record NewLine(UUID distributorItemId, String qty) {
    }

    public record NewOrder(UUID connectionId, UUID branchId, LocalDate expectedDate, String notes, String quoteRef, List<NewLine> lines) {
    }

    @Schema(name = "TradeQuoteLine", description = "problem: NO_RATE (not on the price list) or NOT_MATCHED (say which of your medicines it is); null when it can be ordered. shortOfStock: less in stock than asked for")
    public record QuoteLine(CatalogueItem item, String qty, String freeQty, String amount, boolean shortOfStock, String problem) {
    }

    @Schema(name = "TradeQuote", description = "The price now. Send quoteRef with the order: if anything changed since, the order is refused")
    public record QuoteView(String quoteRef, List<QuoteLine> lines, String total, List<String> offers) {
    }

    @Schema(name = "TradeOrderSummary", description = "status: WAITING (not at the distributor yet; waitingFor APPROVAL or DISTRIBUTOR), SENT, ACCEPTED, REFUSED, WITHDRAWN")
    public record Summary(UUID id, String distributorName, String purchaseOrderNo, String salesOrderNo, String status,
            String waitingFor, int lineCount, String total, Instant createdAt) {
    }

    @Schema(name = "TradeOrderPage")
    public record Page(List<Summary> items, int page, int size, long totalItems, int totalPages) {
    }

    @Schema(name = "TradeOrderLine")
    public record LineView(UUID itemId, String itemName, String distributorCode, String distributorItemName, String hsnCode,
            String gstRate, String qty, String freeQty, String rate, String discountPct, String netRate, String amount) {
    }

    @Schema(name = "TradeOrderDetail")
    public record Detail(UUID id, UUID connectionId, String distributorName, UUID purchaseOrderId, String purchaseOrderNo,
            String purchaseOrderStatus, String salesOrderNo, String status, String waitingFor, String reason, String notes,
            LocalDate expectedDate, String total, Instant createdAt, Instant sentAt, Instant answeredAt, List<LineView> lines) {
    }

    @Transactional(readOnly = true)
    public Page list(String status, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String s = status == null || status.isBlank() ? null : status.trim().toUpperCase(java.util.Locale.ROOT);
        if (s != null && !STATUSES.contains(s)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TRADE_ORDER_STATUS_INVALID", "Choose a status from the list.");
        }
        long total = store.count(tenantId, s);
        List<Summary> rows = store.page(tenantId, s, (long) page * size, size).stream().map(r -> new Summary(r.id(),
                r.distributorName(), r.purchaseOrderNo(), r.salesOrderNo(), r.status(), r.waitingFor(), r.lineCount(),
                TradeMaths.money(r.total()), r.createdAt())).toList();
        return new Page(rows, page, size, total, (int) ((total + size - 1) / size));
    }

    @Transactional(readOnly = true)
    public Detail get(UUID id) {
        permissions.require(VIEW);
        return detail(find(id));
    }

    public QuoteView quote(UUID connectionId, List<NewLine> lines) {
        permissions.require(MANAGE);
        return priced(gateway.link(connectionId), quantities(lines)).view();
    }

    /** The order an earlier {@link #place} with this key made. */
    Optional<Detail> placed(UUID key) {
        return store.findByKey(TenantContext.requireTenantId(), key).map(this::detail);
    }

    public Detail place(NewOrder cmd, UUID key) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        if (key == null) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "COMMON_IDEMPOTENCY_KEY_REQUIRED",
                    "Send an Idempotency-Key with the order.");
        }
        TradeOrderStore.Row earlier = store.findByKey(tenantId, key).orElse(null);
        if (earlier != null) {
            return replay(earlier, cmd);
        }
        Row link = gateway.link(cmd.connectionId());
        Priced now = priced(link, quantities(cmd.lines()));
        if (!now.view().quoteRef().equals(cmd.quoteRef())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "TRADE_RATE_CHANGED",
                    "A rate, scheme or medicine changed since you looked. Check the new prices and order again.");
        }
        checkOrderable(now.view());
        String notes = cmd.notes() == null || cmd.notes().isBlank() ? null : cmd.notes().trim();
        UUID id = Uuids.v7();
        try {
            tx.executeWithoutResult(s -> {
                UUID userId = TenantContext.userId().orElse(null);
                Instant at = clock.instant();
                for (QuoteLine l : now.view().lines()) {
                    maps.save(tenantId, link.id(), l.item().distributorItemId(), l.item().match().itemId(),
                            l.item().match().matchedBy(), userId, at);
                }
                PurchaseOrders.Ref po = purchaseOrders.create(link.supplierId(), cmd.branchId(), cmd.expectedDate(), notes,
                        now.lines().stream().map(l -> new PurchaseOrders.Line(l.itemId(), TradeMaths.plain(l.qty()),
                                TradeMaths.plain(l.netRate()))).toList(), key);
                store.insert(id, tenantId, link.distributorId(), link.id(), po.id(), po.docNo(), notes, cmd.expectedDate(),
                        now.total(), key, now.lines(), userId, at);
                audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.TRADE_ORDER, id,
                        "Ordered online from " + link.distributorName() + " with " + po.docNo())
                        .after(Map.of("purchaseOrder", po.docNo(), "lines", now.lines().size(), "total", TradeMaths.money(now.total()))));
            });
        } catch (DuplicateKeyException e) {
            // The same key twice at the same moment: one got through, return that one.
            return replay(store.findByKey(tenantId, key).orElseThrow(() -> e), cmd);
        }
        return deliver(link, find(id));
    }

    /** Sends a WAITING order again. Prices must still be the ones agreed; otherwise it is withdrawn and ordered anew. */
    public Detail send(UUID id) {
        permissions.require(MANAGE);
        TradeOrderStore.Row order = find(id);
        if (!"WAITING".equals(order.status())) {
            return detail(order);
        }
        Row link = gateway.link(order.connectionId());
        List<Line> agreed = store.lines(TenantContext.requireTenantId(), id);
        Map<UUID, BigDecimal> qty = new LinkedHashMap<>();
        agreed.forEach(l -> qty.put(l.distributorItemId(), l.qty()));
        Map<UUID, Offer> offers = gateway.price(link, qty).lines().stream().collect(Collectors.toMap(Offer::id, Function.identity()));
        for (Line l : agreed) {
            Offer o = offers.get(l.distributorItemId());
            if (o == null || o.price().rate() == null || o.price().rate().compareTo(l.rate()) != 0
                    || o.price().discountPct().compareTo(l.discountPct()) != 0 || o.price().freeQty().compareTo(l.freeQty()) != 0) {
                throw new MarunthagamException(HttpStatus.CONFLICT, "TRADE_RATE_CHANGED", "The price of " + l.distributorName()
                        + " changed since you ordered. Withdraw this order and order again.");
            }
        }
        return deliver(link, order);
    }

    /**
     * Takes back an order the distributor hasn't confirmed, and cancels its purchase order. For a refused order (or one
     * already withdrawn whose purchase order is still open) only the purchase order is cancelled.
     */
    public Detail withdraw(UUID id, String typedReason) {
        permissions.require(MANAGE);
        String reason = typedReason == null ? "" : typedReason.trim().replaceAll("\\s+", " ");
        if (reason.isEmpty() || reason.length() > REASON_MAX) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TRADE_REASON_INVALID",
                    "Say why, in up to " + REASON_MAX + " characters.").setProperty("field", "reason");
        }
        TradeOrderStore.Row order = find(id);
        switch (order.status()) {
            case "ACCEPTED" -> throw accepted(order);
            case "WAITING" -> {
                if (!store.withdrawn(id, "WAITING", reason, clock.instant())) {
                    throw moved();
                }
            }
            case "SENT" -> {
                boolean done = Boolean.TRUE.equals(OtherBusiness.call(order.distributorId(), () -> tx.execute(s -> {
                    boolean ok = ordering.withdraw(order.salesOrderId(), reason)
                            && store.withdrawn(id, "SENT", reason, clock.instant());
                    if (!ok) {
                        s.setRollbackOnly();
                    }
                    return ok;
                })));
                if (!done) {
                    throw "ACCEPTED".equals(find(id).status()) ? accepted(order) : moved();
                }
            }
            default -> { }
        }
        tx.executeWithoutResult(s -> {
            purchaseOrders.cancel(order.purchaseOrderId(), reason);
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.TRADE_ORDER, id,
                    "Withdrew the order " + order.purchaseOrderNo() + " to " + order.distributorName())
                    .before(Map.of("status", order.status())).after(Map.of("reason", reason)));
        });
        return detail(find(id));
    }

    // ------------------------------------------------------------------ helpers

    private record Priced(QuoteView view, List<Line> lines, BigDecimal total) {
    }

    private Priced priced(Row link, Map<UUID, BigDecimal> qty) {
        Offers offers = gateway.price(link, qty);
        if (offers.lines().size() != qty.size()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "TRADE_ITEM_NOT_FOUND",
                    "The distributor no longer sells one of these medicines. Search for it again.");
        }
        Map<UUID, Match> matches = catalogue.matches(link, offers.lines());
        List<QuoteLine> views = new ArrayList<>();
        List<Line> lines = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        StringBuilder seen = new StringBuilder(link.id().toString());
        for (Offer o : offers.lines()) {
            BigDecimal q = qty.get(o.id());
            BigDecimal rate = o.price().rate();
            BigDecimal pct = o.price().discountPct();
            BigDecimal free = o.price().freeQty();
            Match m = matches.get(o.id());
            BigDecimal amount = rate == null ? null : TradeMaths.amount(q, rate, pct);
            String problem = rate == null ? "NO_RATE" : m == null ? "NOT_MATCHED" : null;
            views.add(new QuoteLine(TradeCatalogueService.view(o, m), TradeMaths.plain(q), TradeMaths.plain(free),
                    TradeMaths.money(amount), q.add(free).compareTo(o.price().available()) > 0, problem));
            seen.append('|').append(o.id()).append(':').append(TradeMaths.plain(q)).append(':').append(TradeMaths.plain(free))
                    .append(':').append(TradeMaths.plain(rate)).append(':').append(TradeMaths.plain(pct))
                    .append(':').append(m == null ? null : m.itemId());
            if (problem == null) {
                total = total.add(amount);
                lines.add(new Line(m.itemId(), m.name(), o.id(), o.code(), o.item().name(), o.item().hsnCode(), o.gstRate(),
                        q, free, rate, pct, TradeMaths.netRate(rate, pct), amount));
            }
        }
        return new Priced(new QuoteView(OneTimeTokens.sha256Hex(seen.toString()), views, TradeMaths.money(total),
                offers.schemes()), lines, total);
    }

    private static void checkOrderable(QuoteView quote) {
        Map<UUID, String> mine = new HashMap<>();
        for (int i = 0; i < quote.lines().size(); i++) {
            QuoteLine l = quote.lines().get(i);
            String field = "lines[" + i + "].distributorItemId";
            if ("NO_RATE".equals(l.problem())) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "TRADE_ITEM_NO_RATE", l.item().name()
                        + " has no rate for you. Ask the distributor to put it on your price list.").setProperty("field", field);
            }
            if (l.problem() != null) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "TRADE_ITEM_NOT_MATCHED",
                        "Say which of your medicines " + l.item().name() + " is.").setProperty("field", field);
            }
            String other = mine.putIfAbsent(l.item().match().itemId(), l.item().name());
            if (other != null) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "TRADE_ITEM_TWICE", other + " and " + l.item().name()
                        + " are both matched to your " + l.item().match().name() + ". Change one or order them separately.")
                        .setProperty("field", field);
            }
        }
    }

    /** Steps 2 and 3. Never throws for the other business's reasons: the order then stays WAITING and says for what. */
    private Detail deliver(Row link, TradeOrderStore.Row order) {
        UUID me = TenantContext.requireTenantId();
        if (!purchaseOrders.issue(order.purchaseOrderId())) {
            store.waitFor(me, order.id(), "APPROVAL", clock.instant());
            return detail(find(order.id()));
        }
        List<Line> lines = store.lines(me, order.id());
        String note = "Their order " + order.purchaseOrderNo() + (order.notes() == null ? "" : ". " + order.notes());
        try {
            if (!gateway.open(link)) {
                throw DistributorGateway.notReady(link.distributorName());
            }
            gateway.as(link, () -> tx.execute(s -> {
                if (store.lockWaiting(link.distributorId(), order.id())) {
                    RetailerOrdering.Placed so = ordering.place(RetailerOrdering.SOURCE, link.branchId(), link.customerId(), order.expectedDate(), note,
                            lines.stream().map(l -> new RetailerOrdering.Line(l.distributorItemId(), l.qty(), l.freeQty(),
                                    l.rate(), l.discountPct())).toList(), order.id());
                    store.sent(link.distributorId(), order.id(), so.id(), so.docNo(), clock.instant());
                }
                return null;
            }));
        } catch (RuntimeException e) {
            LOG.warn("Online order {} could not be placed with the distributor: {}", order.id(),
                    e instanceof MarunthagamException m ? m.code() : e.getClass().getSimpleName());
            store.waitFor(me, order.id(), "DISTRIBUTOR", clock.instant());
        }
        return detail(find(order.id()));
    }

    private Map<UUID, BigDecimal> quantities(List<NewLine> lines) {
        if (lines == null || lines.isEmpty()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TRADE_LINES_REQUIRED", "Add at least one medicine to the order.")
                    .setProperty("field", "lines");
        }
        if (lines.size() > properties.maxLines()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TRADE_TOO_MANY_LINES", "An order can have at most "
                    + properties.maxLines() + " medicines. Split it into two orders.").setProperty("field", "lines");
        }
        Map<UUID, BigDecimal> out = new LinkedHashMap<>();
        Set<UUID> seen = new HashSet<>();
        for (int i = 0; i < lines.size(); i++) {
            NewLine l = lines.get(i);
            if (l.distributorItemId() == null || !seen.add(l.distributorItemId())) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "TRADE_DUPLICATE_ITEM",
                        "This medicine is already on the order. Change its quantity instead.")
                        .setProperty("field", "lines[" + i + "].distributorItemId");
            }
            String text = l.qty() == null ? "" : l.qty().trim();
            if (!QTY.matcher(text).matches() || new BigDecimal(text).signum() <= 0) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TRADE_QTY_INVALID",
                        "Enter a quantity above 0 and below 100000, with up to 3 decimals.")
                        .setProperty("field", "lines[" + i + "].qty");
            }
            out.put(l.distributorItemId(), new BigDecimal(text));
        }
        return out;
    }

    private Detail replay(TradeOrderStore.Row earlier, NewOrder cmd) {
        if (!earlier.connectionId().equals(cmd.connectionId())) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "COMMON_IDEMPOTENCY_MISMATCH",
                    "This request was already used for a different order.");
        }
        return detail(earlier);
    }

    private TradeOrderStore.Row find(UUID id) {
        return store.find(TenantContext.requireTenantId(), id).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "TRADE_ORDER_NOT_FOUND", "This order doesn't exist."));
    }

    private static MarunthagamException accepted(TradeOrderStore.Row o) {
        return new MarunthagamException(HttpStatus.CONFLICT, "TRADE_ORDER_ACCEPTED",
                o.distributorName() + " already confirmed this order. Ask them to cancel it.");
    }

    private static MarunthagamException moved() {
        return new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                "This order changed just now. Reload to see the latest and try again.");
    }

    private Detail detail(TradeOrderStore.Row o) {
        UUID me = TenantContext.requireTenantId();
        return new Detail(o.id(), o.connectionId(), o.distributorName(), o.purchaseOrderId(), o.purchaseOrderNo(),
                purchaseOrders.get(o.purchaseOrderId()).status(), o.salesOrderNo(), o.status(), o.waitingFor(), o.reason(),
                o.notes(), o.expectedDate(), TradeMaths.money(o.total()), o.createdAt(), o.sentAt(), o.answeredAt(),
                store.lines(me, o.id()).stream().map(l -> new LineView(l.itemId(), l.itemName(), l.distributorCode(),
                        l.distributorName(), l.hsnCode(), TradeMaths.plain(l.gstRate()), TradeMaths.plain(l.qty()),
                        TradeMaths.plain(l.freeQty()), TradeMaths.money(l.rate()), TradeMaths.plain(l.discountPct()),
                        TradeMaths.money(l.netRate()), TradeMaths.money(l.amount()))).toList());
    }
}
