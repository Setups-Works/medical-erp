package com.setupsworks.marunthagam.modules.fieldsales.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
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

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.catalog.api.BillingItems;
import com.setupsworks.marunthagam.modules.fieldsales.repository.FieldVisitStore;
import com.setupsworks.marunthagam.modules.party.api.CustomerDues;
import com.setupsworks.marunthagam.modules.sales.api.FieldSelling;
import com.setupsworks.marunthagam.modules.sales.api.FieldSelling.FieldCustomer;
import com.setupsworks.marunthagam.modules.sales.api.RetailerOrdering;
import com.setupsworks.marunthagam.modules.sales.api.SalesmanLookup.SalesmanRef;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

/** What a salesman reads before and during a visit (MOB-02): the day, a customer's sheet, medicines and prices. Writes nothing. */
@Service
public class FieldSalesService {

    static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
    static final String OUTCOMES = "visit_outcome";
    private static final int MIN_SEARCH = 2;
    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final Pattern QTY = Pattern.compile("^(0|[1-9][0-9]{0,4})(\\.[0-9]{1,3})?$");

    @Schema(name = "FieldOption")
    public record Option(String code, String label) {
    }

    @Schema(name = "FieldBranch")
    public record Branch(UUID id, String name) {
    }

    @Schema(name = "FieldMe", description = "salesmanId empty: the login isn't linked to a salesman. outcomes: how a visit without an order can end. offlineHours: how long a phone may keep the day")
    public record Me(UUID salesmanId, String salesmanName, boolean canSeeTeam, boolean canLinkLogins, List<Branch> branches,
            List<Option> outcomes, int maxLines, int offlineHours, int lateDays, LocalDate today) {
    }

    @Schema(name = "FieldCustomer", description = "today: their route is visited today. visitedToday: how the last visit today ended (ORDER or an outcome code), empty when not visited")
    public record Customer(UUID id, String name, String phone, String route, List<Integer> days, boolean today, String visitedToday) {
    }

    @Schema(name = "FieldDay", description = "orders and orderValue: what this salesman took today, before GST, cancelled ones left out")
    public record Day(LocalDate date, List<Customer> customers, int orders, String orderValue) {
    }

    /** What was ordered in some visits: how many orders, and their worth before GST. Cancelled ones don't count. */
    record Ordered(int orders, String value) {
    }

    @Schema(name = "FieldItem", description = "Money before GST as decimal text. rate empty: not on this customer's price list, so it can't be ordered")
    public record Item(UUID itemId, String code, String name, String packLabel, String manufacturer, String rate, String discountPct,
            String netRate, String freeScheme, String stockQty) {
    }

    @Schema(name = "FieldCustomerSheet", description = "What the salesman needs at the shop. creditLimit and available empty: no limit set. usual: medicines they buy most, priced for them. offers: bill-value schemes in words")
    public record Sheet(UUID customerId, String name, String phone, String route, String creditLimit, String outstanding, String overdue,
            String openOrders, String available, List<Item> usual, List<String> offers) {
    }

    @Schema(name = "FieldItems")
    public record Items(List<Item> items, List<String> offers) {
    }

    @Schema(name = "FieldItemName", description = "For searching on the phone without a connection: no price")
    public record ItemName(UUID itemId, String code, String name, String packLabel) {
    }

    @Schema(name = "FieldItemNames")
    public record ItemNames(List<ItemName> items) {
    }

    public record AskLine(UUID itemId, String qty) {
    }

    @Schema(name = "FieldQuoteLine", description = "problem: NO_RATE")
    public record QuoteLine(Item item, String qty, String freeQty, String amount, boolean shortOfStock, String problem) {
    }

    @Schema(name = "FieldQuote", description = "overLimit: with this order the customer goes over their credit limit, so the office may hold it")
    public record Quote(List<QuoteLine> lines, String total, List<String> offers, boolean overLimit) {
    }

    /** A priced order: the view and the lines to place. */
    record Priced(Quote view, List<RetailerOrdering.Line> lines) {
    }

    private final FieldAccess access;
    private final FieldVisitStore visits;
    private final FieldSelling selling;
    private final RetailerOrdering ordering;
    private final BillingItems items;
    private final CustomerDues dues;
    private final LookupLists lookups;
    private final FieldSalesProperties properties;
    private final Clock clock;

    FieldSalesService(FieldAccess access, FieldVisitStore visits, FieldSelling selling, RetailerOrdering ordering, BillingItems items,
            CustomerDues dues, LookupLists lookups, FieldSalesProperties properties, Clock clock) {
        this.access = access;
        this.visits = visits;
        this.selling = selling;
        this.ordering = ordering;
        this.items = items;
        this.dues = dues;
        this.lookups = lookups;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public Me me() {
        access.require(FieldAccess.VISIT);
        SalesmanRef s = access.linked();
        return new Me(s == null ? null : s.id(), s == null ? null : s.name(), access.may(FieldAccess.TEAM), access.may(FieldAccess.LOGINS),
                access.usableBranches().stream().map(b -> new Branch(b.id(), b.name())).toList(),
                lookups.options(OUTCOMES).stream().map(o -> new Option(o.code(), o.label())).toList(),
                properties.maxLines(), properties.offlineHours(), properties.lateDays(), today());
    }

    @Transactional(readOnly = true)
    public Day day() {
        SalesmanRef me = access.salesman();
        UUID tenantId = TenantContext.requireTenantId();
        LocalDate today = today();
        List<FieldCustomer> mine = selling.customersOf(tenantId, me.id());
        // Newest first, so the first one seen for a customer is the last visit.
        List<FieldVisitStore.Row> rows = visits.page(tenantId, new FieldVisitStore.Filter(me.id(), null, today, today), 0, Integer.MAX_VALUE);
        Map<UUID, String> visited = rows.stream()
                .collect(Collectors.toMap(FieldVisitStore.Row::customerId, FieldVisitStore.Row::outcome, (last, older) -> last));
        int weekday = today.getDayOfWeek().getValue();
        Ordered ordered = ordered(rows, ordersOf(tenantId, rows));
        return new Day(today, mine.stream().map(c -> new Customer(c.id(), c.name(), c.phone(), c.route(), c.days(),
                c.days().contains(weekday), visited.get(c.id()))).toList(), ordered.orders(), ordered.value());
    }

    @Transactional(readOnly = true)
    public Sheet sheet(UUID customerId, UUID branchId) {
        FieldCustomer c = access.customer(access.salesman(), customerId);
        UUID tenantId = TenantContext.requireTenantId();
        FieldSelling.Credit credit = selling.credit(tenantId, customerId);
        List<UUID> usual = selling.usualItems(tenantId, customerId, properties.usualItems());
        Map<UUID, BillingItems.Item> found = items.find(tenantId, usual).stream().filter(i -> !i.discontinued())
                .collect(Collectors.toMap(BillingItems.Item::id, Function.identity()));
        Items priced = priced(access.branch(branchId), customerId, usual.stream().map(found::get).filter(java.util.Objects::nonNull).toList());
        return new Sheet(c.id(), c.name(), c.phone(), c.route(), money(credit.limit()), money(credit.outstanding()),
                money(dues.of(tenantId, customerId).overdue()), money(credit.openOrders()), money(credit.available()), priced.items(), priced.offers());
    }

    @Transactional(readOnly = true)
    public Items search(UUID customerId, UUID branchId, String text) {
        access.customer(access.salesman(), customerId);
        String q = text == null ? "" : text.trim().replaceAll("\\s+", " ");
        if (q.length() < MIN_SEARCH) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "FIELD_SEARCH_TOO_SHORT", "Type at least " + MIN_SEARCH + " letters to search.");
        }
        return priced(access.branch(branchId), customerId, items.search(TenantContext.requireTenantId(), q, properties.searchLimit()).stream()
                .filter(i -> !i.discontinued()).toList());
    }

    @Transactional(readOnly = true)
    public ItemNames names() {
        access.salesman();
        return new ItemNames(items.all(TenantContext.requireTenantId(), properties.offlineItems()).stream()
                .map(i -> new ItemName(i.id(), i.code(), i.name(), i.packLabel())).toList());
    }

    @Transactional(readOnly = true)
    public Quote quote(UUID customerId, UUID branchId, List<AskLine> lines) {
        access.customer(access.salesman(), customerId);
        return price(access.branch(branchId), customerId, lines).view();
    }

    // ------------------------------------------------------------------ shared with FieldVisitService

    Map<UUID, RetailerOrdering.OrderView> ordersOf(UUID tenantId, List<FieldVisitStore.Row> rows) {
        return selling.orders(tenantId, rows.stream().map(FieldVisitStore.Row::orderId).filter(java.util.Objects::nonNull).toList());
    }

    static Ordered ordered(List<FieldVisitStore.Row> rows, Map<UUID, RetailerOrdering.OrderView> orders) {
        List<RetailerOrdering.OrderView> live = rows.stream().map(r -> orders.get(r.orderId())).filter(o -> o != null && !"CANCELLED".equals(o.status())).toList();
        return new Ordered(live.size(), money(live.stream().map(RetailerOrdering.OrderView::total).reduce(BigDecimal.ZERO, BigDecimal::add)));
    }

    /** Prices an order for a customer the caller has already checked. */
    Priced price(UUID branchId, UUID customerId, List<AskLine> asked) {
        UUID tenantId = TenantContext.requireTenantId();
        Map<UUID, BigDecimal> qty = quantities(asked);
        Map<UUID, BillingItems.Item> found = items.find(tenantId, qty.keySet()).stream().filter(i -> !i.discontinued())
                .collect(Collectors.toMap(BillingItems.Item::id, Function.identity()));
        for (UUID id : qty.keySet()) {
            if (!found.containsKey(id)) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "FIELD_ITEM_NOT_SOLD",
                        "One of these medicines is no longer sold. Remove it and send again.").setProperty("itemId", id.toString());
            }
        }
        RetailerOrdering.Quotes quotes = ordering.quote(branchId, customerId,
                qty.entrySet().stream().map(e -> new RetailerOrdering.Ask(e.getKey(), e.getValue())).toList());
        List<QuoteLine> views = new ArrayList<>();
        List<RetailerOrdering.Line> lines = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        for (RetailerOrdering.Quote q : quotes.lines()) {
            BigDecimal n = qty.get(q.itemId());
            BigDecimal amount = q.rate() == null ? null : amount(n, q);
            if (amount != null) {
                total = total.add(amount);
                lines.add(new RetailerOrdering.Line(q.itemId(), n, q.freeQty(), q.rate(), q.discountPct()));
            }
            views.add(new QuoteLine(item(found.get(q.itemId()), q), plain(n), plain(q.freeQty()), money(amount),
                    n.add(q.freeQty()).compareTo(q.available()) > 0, amount == null ? "NO_RATE" : null));
        }
        BigDecimal available = selling.credit(tenantId, customerId).available();
        return new Priced(new Quote(views, money(total), quotes.offers(), available != null && total.compareTo(available) > 0), lines);
    }

    LocalDate today() {
        return LocalDate.now(clock.withZone(INDIA));
    }

    private Items priced(UUID branchId, UUID customerId, List<BillingItems.Item> found) {
        RetailerOrdering.Quotes q = ordering.quote(branchId, customerId, found.stream().map(i -> new RetailerOrdering.Ask(i.id(), null)).toList());
        List<Item> out = new ArrayList<>();
        for (int i = 0; i < found.size(); i++) {
            out.add(item(found.get(i), q.lines().get(i)));
        }
        return new Items(out, q.offers());
    }

    private Map<UUID, BigDecimal> quantities(List<AskLine> lines) {
        if (lines == null || lines.isEmpty() || lines.size() > properties.maxLines()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "FIELD_ORDER_LINES", "An order has 1 to " + properties.maxLines() + " medicines.")
                    .setProperty("field", "lines");
        }
        Map<UUID, BigDecimal> out = new LinkedHashMap<>();
        for (AskLine l : lines) {
            String text = l.qty() == null ? "" : l.qty().trim();
            if (!QTY.matcher(text).matches() || new BigDecimal(text).signum() <= 0) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "FIELD_QTY_INVALID",
                        "Enter a quantity above 0 and below 100000, with up to 3 decimals.").setProperty("field", "qty");
            }
            if (out.put(l.itemId(), new BigDecimal(text)) != null) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "FIELD_ITEM_TWICE", "A medicine is in the order twice.").setProperty("field", "lines");
            }
        }
        return out;
    }

    private static Item item(BillingItems.Item i, RetailerOrdering.Quote q) {
        return new Item(i.id(), i.code(), i.name(), i.packLabel(), i.manufacturerName(), money(q.rate()), plain(q.discountPct()),
                q.rate() == null ? null : money(amount(BigDecimal.ONE, q)), q.freeScheme(), plain(q.available()));
    }

    /** CALCULATIONS.md section 3, as sales_order_line checks it. */
    private static BigDecimal amount(BigDecimal qty, RetailerOrdering.Quote q) {
        return qty.multiply(q.rate()).multiply(HUNDRED.subtract(q.discountPct())).divide(HUNDRED, 4, RoundingMode.HALF_UP);
    }

    static String plain(BigDecimal v) {
        return v == null ? null : v.signum() == 0 ? "0" : v.stripTrailingZeros().toPlainString();
    }

    static String money(BigDecimal v) {
        return v == null ? null : v.setScale(4, RoundingMode.HALF_UP).toPlainString();
    }
}
