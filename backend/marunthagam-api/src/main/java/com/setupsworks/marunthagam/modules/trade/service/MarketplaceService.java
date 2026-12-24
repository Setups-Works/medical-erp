package com.setupsworks.marunthagam.modules.trade.service;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.catalog.api.BillingItems;
import com.setupsworks.marunthagam.modules.party.api.SupplierLookup;
import com.setupsworks.marunthagam.modules.purchase.api.PurchaseOrders;
import com.setupsworks.marunthagam.modules.purchase.api.SupplierOffers;
import com.setupsworks.marunthagam.modules.trade.domain.OfferRank;
import com.setupsworks.marunthagam.modules.trade.domain.TradeMaths;
import com.setupsworks.marunthagam.modules.trade.repository.TradeConnectionStore;
import com.setupsworks.marunthagam.modules.trade.repository.TradeConnectionStore.Row;
import com.setupsworks.marunthagam.modules.trade.repository.TradeItemMapStore;
import com.setupsworks.marunthagam.modules.trade.service.TradeCatalogueService.Match;
import com.setupsworks.marunthagam.modules.trade.service.TradeOrderService.QuoteLine;
import com.setupsworks.marunthagam.modules.trade.service.TradeOrderService.QuoteView;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Every distributor on one screen (PUR-18): those linked on Marunthagam at their live rate, scheme and stock, the others by the
 * price list they sent or the rate contract agreed with them. A basket becomes one purchase order per distributor. An
 * order to a distributor on Marunthagam is placed by {@link TradeOrderService}; any other is an ordinary purchase order the
 * person sends from its page.
 *
 * <p>Nothing here is {@code @Transactional}: {@link DistributorGateway} must not run inside a transaction, and one
 * distributor's order must not undo another's. Each order has its own key made from the request's, so repeating the request
 * returns the orders already made and tries only the others.
 */
@Service
public class MarketplaceService {

    static final String Marunthagam = "MENO";
    static final String LIST = "LIST";
    static final String CONTRACT = "CONTRACT";
    private static final int PO_NOTES_MAX = 500;
    private static final String FREE_NOTE = "Free goods as per your scheme.";
    private static final Pattern QTY = Pattern.compile("^(0|[1-9][0-9]{0,4})(\\.[0-9]{1,3})?$");
    private static final Logger LOG = LoggerFactory.getLogger(MarketplaceService.class);

    private final TradeConnectionStore connections;
    private final DistributorGateway gateway;
    private final TradeCatalogueService catalogue;
    private final TradeItemMapStore maps;
    private final TradeOrderService orders;
    private final PurchaseOrders purchaseOrders;
    private final SupplierOffers supplierOffers;
    private final SupplierLookup suppliers;
    private final BillingItems items;
    private final PermissionChecker permissions;
    private final TradeProperties properties;

    MarketplaceService(TradeConnectionStore connections, DistributorGateway gateway, TradeCatalogueService catalogue,
            TradeItemMapStore maps, TradeOrderService orders, PurchaseOrders purchaseOrders, SupplierOffers supplierOffers,
            SupplierLookup suppliers, BillingItems items, PermissionChecker permissions, TradeProperties properties) {
        this.connections = connections;
        this.gateway = gateway;
        this.catalogue = catalogue;
        this.maps = maps;
        this.orders = orders;
        this.purchaseOrders = purchaseOrders;
        this.supplierOffers = supplierOffers;
        this.suppliers = suppliers;
        this.items = items;
        this.permissions = permissions;
        this.properties = properties;
    }

    // ------------------------------------------------------------------ what the screen sends and receives

    @Schema(name = "MarketplaceOffer", description = "key names the offer in a later call. source: MENO (live), LIST (a price list they sent, asOf its date) or CONTRACT (the agreed rate). "
            + "Money before GST as decimal text. rate empty: they have no rate for us. stockQty empty: not told; inStock empty: not known. "
            + "freeQty, amount and unitCost (amount over paid and free packs) are for the quantity asked. contractRate: the agreed rate is used. problem: NO_RATE or NOT_MATCHED")
    public record Offer(String key, String source, String distributorName, UUID supplierId, UUID connectionId,
            UUID distributorItemId, UUID offerId, String code, String name, String packLabel, String manufacturer, String rate,
            String discountPct, String discountName, boolean contractRate, String freeScheme, String netRate, String stockQty,
            Boolean inStock, LocalDate asOf, String freeQty, String amount, String unitCost, boolean shortOfStock, boolean best,
            String problem) {
    }

    @Schema(name = "MarketplaceItem", description = "One of our medicines and who sells it, best first. itemId empty: the offer isn't matched to one of ours yet")
    public record Item(UUID itemId, String name, String packLabel, String qty, List<Offer> offers) {
    }

    @Schema(name = "MarketplaceItems", description = "unavailable: linked distributors that couldn't answer just now")
    public record Items(List<Item> items, List<String> unavailable) {
    }

    public record AskLine(UUID itemId, String qty, List<String> offerKeys) {
    }

    /** {@code amount} and {@code freeQty} as the person saw them: if either changed, nothing is ordered. */
    public record OrderLine(UUID itemId, String qty, String offerKey, String amount, String freeQty) {
    }

    public record NewOrders(UUID branchId, LocalDate expectedDate, String notes, List<OrderLine> lines) {
    }

    @Schema(name = "MarketplaceOrder", description = "One distributor's order. status: SENT (at the distributor), WAITING (saved, not at the distributor yet), APPROVAL (needs a second person), "
            + "ISSUED (send it to them from the purchase order page) or FAILED (problem says why; repeat the request with the same key to try again). itemIds: our medicines on it")
    public record PlacedOrder(String distributorName, String source, String status, UUID purchaseOrderId,
            String purchaseOrderNo, UUID tradeOrderId, String salesOrderNo, List<UUID> itemIds, String total, String problem) {
    }

    @Schema(name = "MarketplaceOrders")
    public record PlacedOrders(List<PlacedOrder> orders) {
    }

    // ------------------------------------------------------------------ compare

    /** Every distributor's offers for a search, grouped by our own medicine. */
    public Items search(String text) {
        permissions.require(TradeOrderService.MANAGE);
        UUID me = TenantContext.requireTenantId();
        String q = text == null ? "" : text.trim().replaceAll("\\s+", " ");
        if (q.length() < TradeCatalogueService.MIN_SEARCH) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TRADE_SEARCH_TOO_SHORT",
                    "Type at least " + TradeCatalogueService.MIN_SEARCH + " letters to search.");
        }
        Set<UUID> own = items.search(me, q, properties.searchLimit()).stream().map(BillingItems.Item::id)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        List<Found> found = new ArrayList<>();
        List<String> unavailable = new ArrayList<>();
        List<Row> links = links(me);
        for (Row link : links) {
            ask(link, unavailable, () -> {
                List<DistributorGateway.Offer> theirs = new ArrayList<>(gateway.search(link, q, properties.searchLimit()).lines());
                // The same medicine under another name there, matched before.
                Map<UUID, BigDecimal> more = new LinkedHashMap<>();
                maps.matchedTo(me, link.id(), own).forEach(id -> more.put(id, null));
                theirs.forEach(o -> more.remove(o.id()));
                if (!more.isEmpty()) {
                    theirs.addAll(gateway.price(link, more).lines());
                }
                Map<UUID, Match> matches = catalogue.matches(link, theirs);
                return theirs.stream().map(o -> live(link, o, matches.get(o.id()), null)).toList();
            }).ifPresent(found::addAll);
        }
        found.stream().map(Found::itemId).filter(Objects::nonNull).forEach(own::add);
        Set<UUID> linked = suppliersOf(links);
        supplierOffers.search(me, q, own, properties.searchLimit()).stream().filter(o -> !linked.contains(o.supplierId()))
                .forEach(o -> found.add(listed(o, null)));
        Map<UUID, BillingItems.Item> names = own(me, found.stream().map(Found::itemId).filter(Objects::nonNull).toList());
        Map<UUID, List<Found>> byItem = new LinkedHashMap<>();
        List<Item> unmatched = new ArrayList<>();
        for (Found f : found) {
            if (f.itemId() == null) {
                unmatched.add(new Item(null, f.offer().name(), f.offer().packLabel(), null, List.of(f.offer())));
            } else if (names.containsKey(f.itemId())) {
                byItem.computeIfAbsent(f.itemId(), k -> new ArrayList<>()).add(f);
            }
        }
        List<Item> out = new ArrayList<>(byItem.entrySet().stream().map(e -> item(names.get(e.getKey()), null, e.getValue()))
                .sorted(Comparator.comparing(Item::name, String.CASE_INSENSITIVE_ORDER)).toList());
        out.addAll(unmatched);
        return new Items(out, unavailable);
    }

    /** The given offers priced for the quantities wanted, best first. An offer that is gone is left out. */
    public Items compare(List<AskLine> lines) {
        permissions.require(TradeOrderService.MANAGE);
        UUID me = TenantContext.requireTenantId();
        Map<UUID, BigDecimal> qty = quantities(lines == null ? List.of() : lines, AskLine::itemId, AskLine::qty);
        List<Wanted> wanted = lines.stream().flatMap(l -> new LinkedHashSet<>(l.offerKeys()).stream()
                .map(k -> new Wanted(l.itemId(), qty.get(l.itemId()), Key.parse(k)))).toList();
        List<String> unavailable = new ArrayList<>();
        Map<UUID, List<Found>> byItem = price(me, wanted, unavailable).stream().collect(Collectors.groupingBy(Found::itemId));
        Map<UUID, BillingItems.Item> names = own(me, qty.keySet());
        return new Items(qty.keySet().stream().filter(names::containsKey).map(id -> item(names.get(id), qty.get(id),
                byItem.getOrDefault(id, List.of()))).toList(), unavailable);
    }

    // ------------------------------------------------------------------ order

    /** One purchase order per distributor in the basket. */
    public PlacedOrders place(NewOrders cmd, UUID key) {
        permissions.require(TradeOrderService.MANAGE);
        UUID me = TenantContext.requireTenantId();
        if (key == null) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "COMMON_IDEMPOTENCY_KEY_REQUIRED",
                    "Send an Idempotency-Key with the order.");
        }
        List<OrderLine> lines = cmd.lines() == null ? List.of() : cmd.lines();
        Map<UUID, BigDecimal> qty = quantities(lines, OrderLine::itemId, OrderLine::qty);
        // Checked before anything is ordered: a price that moved stops the whole basket, not half of it.
        Map<UUID, List<Chosen>> bySupplier = new LinkedHashMap<>();
        Map<UUID, List<Chosen>> byLink = new LinkedHashMap<>();
        List<Chosen> listed = new ArrayList<>();
        for (OrderLine l : lines) {
            Key k = Key.parse(l.offerKey());
            Chosen c = new Chosen(l, new Wanted(l.itemId(), qty.get(l.itemId()), k));
            if (k.source().equals(Marunthagam)) {
                byLink.computeIfAbsent(k.id(), x -> new ArrayList<>()).add(c);
            } else {
                listed.add(c);
            }
        }
        Map<Wanted, Found> offers = price(me, listed.stream().map(Chosen::wanted).toList(), new ArrayList<>()).stream()
                .collect(Collectors.toMap(Found::wanted, Function.identity()));
        // The offer may be gone when the same request is repeated; the order it already became is still found below.
        listed.forEach(c -> bySupplier.computeIfAbsent(c.wanted().key().supplierId(), x -> new ArrayList<>())
                .add(new Chosen(c.line(), c.wanted(), offers.get(c.wanted()))));
        Map<UUID, String> names = suppliers.names(me, bySupplier.keySet());
        List<Basket> baskets = new ArrayList<>();
        byLink.forEach((link, chosen) -> baskets.add(online(me, link, chosen, cmd, derived(key, link))));
        bySupplier.forEach((supplier, chosen) -> baskets.add(offline(supplier, names.getOrDefault(supplier, ""), chosen, cmd,
                derived(key, supplier))));
        List<PlacedOrder> out = new ArrayList<>();
        MarunthagamException first = null;
        for (Basket b : baskets) {
            try {
                out.add(b.place().get());
            } catch (MarunthagamException e) {
                LOG.warn("One order of a marketplace basket failed: {}", e.code());
                first = first == null ? e : first;
                out.add(new PlacedOrder(b.distributorName(), b.source(), "FAILED", null, null, null, null, b.itemIds(), null, e.getMessage()));
            }
        }
        if (first != null && out.stream().allMatch(o -> "FAILED".equals(o.status()))) {
            throw first;
        }
        return new PlacedOrders(out);
    }

    /** One distributor's part of the basket, checked and ready to order. */
    private record Basket(String distributorName, String source, List<UUID> itemIds, Supplier<PlacedOrder> place) {
    }

    private Basket online(UUID me, UUID connectionId, List<Chosen> chosen, NewOrders cmd, UUID key) {
        Optional<TradeOrderService.Detail> earlier = orders.placed(key);
        if (earlier.isPresent()) {
            return new Basket(earlier.get().distributorName(), Marunthagam, itemIds(chosen), () -> online(earlier.get()));
        }
        String name = connections.find(me, connectionId, false).map(Row::distributorName).orElse("");
        List<TradeOrderService.NewLine> lines = chosen.stream().map(c -> new TradeOrderService.NewLine(c.wanted().key().part(),
                c.line().qty())).toList();
        QuoteView quote = orders.quote(connectionId, lines);
        for (int i = 0; i < chosen.size(); i++) {
            QuoteLine q = quote.lines().get(i);
            Match m = q.item().match();
            if (q.problem() != null || m == null || !m.itemId().equals(chosen.get(i).line().itemId())
                    || !chosen.get(i).saw(q.amount(), q.freeQty())) {
                throw changed();
            }
        }
        return new Basket(name, Marunthagam, itemIds(chosen), () -> online(orders.place(new TradeOrderService.NewOrder(connectionId,
                cmd.branchId(), cmd.expectedDate(), cmd.notes(), quote.quoteRef(), lines), key)));
    }

    private static PlacedOrder online(TradeOrderService.Detail o) {
        String status = "WAITING".equals(o.status()) && "APPROVAL".equals(o.waitingFor()) ? "APPROVAL"
                : "WAITING".equals(o.status()) ? "WAITING" : "SENT";
        return new PlacedOrder(o.distributorName(), Marunthagam, status, o.purchaseOrderId(), o.purchaseOrderNo(), o.id(),
                o.salesOrderNo(), o.lines().stream().map(TradeOrderService.LineView::itemId).toList(), o.total(), null);
    }

    private Basket offline(UUID supplierId, String name, List<Chosen> chosen, NewOrders cmd, UUID key) {
        Optional<PurchaseOrders.Ref> earlier = purchaseOrders.placed(key);
        if (earlier.isEmpty() && chosen.stream().anyMatch(c -> c.found() == null
                || !c.saw(c.found().offer().amount(), c.found().offer().freeQty()))) {
            throw changed();
        }
        String total = TradeMaths.money(chosen.stream().map(c -> new BigDecimal(c.line().amount())).reduce(BigDecimal.ZERO, BigDecimal::add));
        String source = chosen.get(0).wanted().key().source();
        return new Basket(name, source, itemIds(chosen), () -> {
            PurchaseOrders.Ref po = earlier.orElseGet(() -> purchaseOrders.create(supplierId, cmd.branchId(), cmd.expectedDate(),
                    notes(cmd.notes(), chosen), chosen.stream().map(c -> new PurchaseOrders.Line(c.line().itemId(),
                            TradeMaths.plain(c.wanted().qty()), TradeMaths.plain(new BigDecimal(c.found().offer().netRate())))).toList(), key));
            boolean issued = "DRAFT".equals(po.status()) ? purchaseOrders.issue(po.id()) : true;
            return new PlacedOrder(name, source, issued ? "ISSUED" : "APPROVAL", po.id(), po.docNo(), null, null, itemIds(chosen), total, null);
        });
    }

    private static List<UUID> itemIds(List<Chosen> chosen) {
        return chosen.stream().map(c -> c.line().itemId()).toList();
    }

    /** A purchase order has no free quantity of its own, so the notes tell the distributor which free goods we expect. */
    private static String notes(String typed, List<Chosen> chosen) {
        String own = typed == null || typed.isBlank() ? "" : typed.trim() + ". ";
        String free = chosen.stream().filter(c -> new BigDecimal(c.line().freeQty()).signum() > 0)
                .map(c -> c.line().freeQty() + " free " + c.found().offer().name()).collect(Collectors.joining(", "));
        if (free.isEmpty()) {
            return typed;
        }
        String all = own + "With " + free + ".";
        return all.length() <= PO_NOTES_MAX ? all : own + FREE_NOTE;
    }

    // ------------------------------------------------------------------ helpers

    /** How an offer is named between calls: Marunthagam:link:their item, LIST:offer:supplier or CONTRACT:supplier. */
    private record Key(String source, UUID id, UUID part) {

        static Key parse(String text) {
            String[] p = text == null ? new String[0] : text.split(":");
            try {
                if (p.length == 3 && (Marunthagam.equals(p[0]) || LIST.equals(p[0]))) {
                    return new Key(p[0], UUID.fromString(p[1]), UUID.fromString(p[2]));
                }
                if (p.length == 2 && CONTRACT.equals(p[0])) {
                    return new Key(CONTRACT, UUID.fromString(p[1]), null);
                }
            } catch (IllegalArgumentException e) {
                // Not an offer: said below.
            }
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TRADE_OFFER_INVALID", "Search again and choose an offer from the list.");
        }

        /** For LIST and CONTRACT. */
        UUID supplierId() {
            return part == null ? id : part;
        }

        String text() {
            return source + ":" + id + (part == null ? "" : ":" + part);
        }
    }

    private record Wanted(UUID itemId, BigDecimal qty, Key key) {
    }

    private record Found(Wanted wanted, Offer offer) {

        UUID itemId() {
            return wanted.itemId();
        }
    }

    private record Chosen(OrderLine line, Wanted wanted, Found found) {

        Chosen(OrderLine line, Wanted wanted) {
            this(line, wanted, null);
        }

        boolean saw(String amount, String freeQty) {
            return amount != null && new BigDecimal(amount).compareTo(new BigDecimal(line.amount())) == 0
                    && new BigDecimal(freeQty).compareTo(new BigDecimal(line.freeQty())) == 0;
        }
    }

    private List<Found> price(UUID me, List<Wanted> wanted, List<String> unavailable) {
        List<Row> links = links(me);
        List<Found> out = new ArrayList<>();
        for (Row link : links) {
            Map<UUID, Wanted> asked = new LinkedHashMap<>();
            wanted.stream().filter(w -> w.key().source().equals(Marunthagam) && w.key().id().equals(link.id()))
                    .forEach(w -> asked.put(w.key().part(), w));
            if (asked.isEmpty()) {
                continue;
            }
            ask(link, unavailable, () -> {
                Map<UUID, BigDecimal> qty = new LinkedHashMap<>();
                asked.forEach((id, w) -> qty.put(id, w.qty()));
                List<DistributorGateway.Offer> theirs = gateway.price(link, qty).lines();
                Map<UUID, Match> matches = catalogue.matches(link, theirs);
                // Matched to another of ours since: no longer an offer for this medicine.
                return theirs.stream().map(o -> live(link, o, matches.get(o.id()), asked.get(o.id()).qty()))
                        .filter(f -> asked.get(f.offer().distributorItemId()).itemId().equals(f.itemId())).toList();
            }).ifPresent(out::addAll);
        }
        Set<UUID> linked = suppliersOf(links);
        Map<UUID, SupplierOffers.Offer> lists = supplierOffers.find(me, wanted.stream().filter(w -> w.key().source().equals(LIST))
                .map(w -> w.key().id()).toList()).stream().collect(Collectors.toMap(SupplierOffers.Offer::id, Function.identity()));
        List<Wanted> agreed = wanted.stream().filter(w -> w.key().source().equals(CONTRACT)).toList();
        Map<List<UUID>, SupplierOffers.Offer> contracts = new HashMap<>();
        supplierOffers.contracts(me, agreed.stream().map(Wanted::itemId).toList())
                .forEach(o -> contracts.put(List.of(o.supplierId(), o.itemId()), o));
        for (Wanted w : wanted) {
            SupplierOffers.Offer o = switch (w.key().source()) {
                case LIST -> lists.get(w.key().id());
                case CONTRACT -> contracts.get(List.of(w.key().id(), w.itemId()));
                default -> null;
            };
            if (o != null && w.itemId().equals(o.itemId()) && w.key().supplierId().equals(o.supplierId()) && !linked.contains(o.supplierId())) {
                out.add(listed(o, w.qty()));
            }
        }
        return out;
    }

    private static Found live(Row link, DistributorGateway.Offer o, Match m, BigDecimal qty) {
        Key key = new Key(Marunthagam, link.id(), o.id());
        BigDecimal rate = o.price().rate();
        BigDecimal pct = o.price().discountPct();
        BigDecimal free = qty == null ? BigDecimal.ZERO : o.price().freeQty();
        BigDecimal amount = rate == null || qty == null ? null : TradeMaths.amount(qty, rate, pct);
        boolean lacking = qty == null ? !o.inStock() : qty.add(free).compareTo(o.price().available()) > 0;
        UUID item = m == null ? null : m.itemId();
        return new Found(new Wanted(item, qty, key), new Offer(key.text(), Marunthagam, link.distributorName(), link.supplierId(), link.id(),
                o.id(), null, o.code(), o.item().name(), o.item().packLabel(), o.item().manufacturerName(), TradeMaths.money(rate),
                TradeMaths.plain(pct), o.price().discountName(), false, o.price().freeScheme(),
                rate == null ? null : TradeMaths.money(TradeMaths.netRate(rate, pct)), TradeMaths.plain(o.stockQty()), o.inStock(),
                null, TradeMaths.plain(free), TradeMaths.money(amount), unitCost(amount, qty, free), lacking, false,
                rate == null ? "NO_RATE" : m == null ? "NOT_MATCHED" : null));
    }

    private static Found listed(SupplierOffers.Offer o, BigDecimal qty) {
        Key key = o.id() == null ? new Key(CONTRACT, o.supplierId(), null) : new Key(LIST, o.id(), o.supplierId());
        BigDecimal free = OfferRank.freeFor(qty, o.schemeBuy(), o.schemeFree());
        BigDecimal amount = qty == null ? null : TradeMaths.amount(qty, o.rate(), o.discountPct());
        Boolean inStock = o.stockQty() == null ? null : Boolean.valueOf(o.stockQty().signum() > 0);
        boolean lacking = o.stockQty() != null
                && (qty == null ? o.stockQty().signum() == 0 : qty.add(free).compareTo(o.stockQty()) > 0);
        return new Found(new Wanted(o.itemId(), qty, key), new Offer(key.text(), key.source(), o.supplierName(), o.supplierId(), null,
                null, o.id(), o.code(), o.name(), o.packLabel(), o.manufacturer(), TradeMaths.money(o.rate()),
                TradeMaths.plain(o.discountPct()), null, o.contract(),
                o.schemeBuy() == null ? null : TradeMaths.plain(o.schemeBuy()) + " + " + TradeMaths.plain(o.schemeFree()) + " free",
                TradeMaths.money(TradeMaths.netRate(o.rate(), o.discountPct())), TradeMaths.plain(o.stockQty()), inStock, o.asOf(),
                TradeMaths.plain(free), TradeMaths.money(amount), unitCost(amount, qty, free), lacking, false,
                o.itemId() == null ? "NOT_MATCHED" : null));
    }

    private static String unitCost(BigDecimal amount, BigDecimal qty, BigDecimal free) {
        return amount == null ? null : TradeMaths.money(OfferRank.unitCost(amount, qty, free));
    }

    /** Best first; without a quantity the net rate decides, because a scheme only counts from its slab on. */
    private static Item item(BillingItems.Item own, BigDecimal qty, List<Found> found) {
        List<Offer> sorted = found.stream().map(Found::offer).sorted(Comparator.comparing(MarketplaceService::rank)).toList();
        List<Offer> out = new ArrayList<>();
        for (int i = 0; i < sorted.size(); i++) {
            Offer o = sorted.get(i);
            out.add(i == 0 && o.problem() == null && !o.shortOfStock() ? best(o) : o);
        }
        return new Item(own.id(), own.name(), own.packLabel(), TradeMaths.plain(qty), out);
    }

    private static OfferRank rank(Offer o) {
        String cost = o.unitCost() == null ? o.netRate() : o.unitCost();
        return new OfferRank(o.problem() == null, o.shortOfStock(), cost == null ? null : new BigDecimal(cost), o.distributorName());
    }

    private static Offer best(Offer o) {
        return new Offer(o.key(), o.source(), o.distributorName(), o.supplierId(), o.connectionId(), o.distributorItemId(), o.offerId(),
                o.code(), o.name(), o.packLabel(), o.manufacturer(), o.rate(), o.discountPct(), o.discountName(), o.contractRate(),
                o.freeScheme(), o.netRate(), o.stockQty(), o.inStock(), o.asOf(), o.freeQty(), o.amount(), o.unitCost(),
                o.shortOfStock(), true, o.problem());
    }

    /** One distributor that can't answer never hides the others. */
    private static <T> Optional<T> ask(Row link, List<String> unavailable, Supplier<T> work) {
        try {
            return Optional.of(work.get());
        } catch (RuntimeException e) {
            LOG.warn("Distributor link {} left out of the marketplace: {}", link.id(),
                    e instanceof MarunthagamException m ? m.code() : e.getClass().getSimpleName());
            unavailable.add(link.distributorName());
            return Optional.empty();
        }
    }

    private List<Row> links(UUID me) {
        return connections.asRetailer(me).stream().filter(Row::active).toList();
    }

    /** A distributor on Marunthagam is read live, so an old list or contract of the same supplier isn't shown beside it. */
    private static Set<UUID> suppliersOf(List<Row> links) {
        return links.stream().map(Row::supplierId).collect(Collectors.toSet());
    }

    private Map<UUID, BillingItems.Item> own(UUID me, Collection<UUID> ids) {
        return items.find(me, new HashSet<>(ids)).stream().filter(i -> !i.discontinued())
                .collect(Collectors.toMap(BillingItems.Item::id, Function.identity()));
    }

    private <L> Map<UUID, BigDecimal> quantities(List<L> lines, Function<L, UUID> item, Function<L, String> qty) {
        if (lines.isEmpty()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TRADE_LINES_REQUIRED", "Add at least one medicine to the order.")
                    .setProperty("field", "lines");
        }
        if (lines.size() > properties.maxLines()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TRADE_TOO_MANY_LINES", "An order can have at most "
                    + properties.maxLines() + " medicines. Split it into two orders.").setProperty("field", "lines");
        }
        Map<UUID, BigDecimal> out = new LinkedHashMap<>();
        for (int i = 0; i < lines.size(); i++) {
            String text = qty.apply(lines.get(i)) == null ? "" : qty.apply(lines.get(i)).trim();
            if (!QTY.matcher(text).matches() || new BigDecimal(text).signum() <= 0) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "TRADE_QTY_INVALID",
                        "Enter a quantity above 0 and below 100000, with up to 3 decimals.").setProperty("field", "lines[" + i + "].qty");
            }
            if (item.apply(lines.get(i)) == null || out.put(item.apply(lines.get(i)), new BigDecimal(text)) != null) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "TRADE_DUPLICATE_ITEM",
                        "This medicine is already on the order. Change its quantity instead.").setProperty("field", "lines[" + i + "].itemId");
            }
        }
        return out;
    }

    private static UUID derived(UUID key, UUID part) {
        return UUID.nameUUIDFromBytes((key + ":" + part).getBytes(StandardCharsets.UTF_8));
    }

    private static MarunthagamException changed() {
        return new MarunthagamException(HttpStatus.CONFLICT, "TRADE_RATE_CHANGED",
                "A rate, scheme or medicine changed since you looked. Check the new prices and order again.");
    }
}
