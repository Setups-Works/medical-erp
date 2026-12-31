package com.setupsworks.marunthagam.modules.fieldsales.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.fieldsales.repository.FieldVisitStore;
import com.setupsworks.marunthagam.modules.fieldsales.repository.FieldVisitStore.Row;
import com.setupsworks.marunthagam.modules.fieldsales.service.FieldSalesService.AskLine;
import com.setupsworks.marunthagam.modules.fieldsales.service.FieldSalesService.Item;
import com.setupsworks.marunthagam.modules.fieldsales.service.FieldSalesService.Priced;
import com.setupsworks.marunthagam.modules.fieldsales.service.FieldSalesService.QuoteLine;
import com.setupsworks.marunthagam.modules.sales.api.FieldSelling;
import com.setupsworks.marunthagam.modules.sales.api.FieldSelling.FieldCustomer;
import com.setupsworks.marunthagam.modules.sales.api.RetailerOrdering;
import com.setupsworks.marunthagam.modules.sales.api.RetailerOrdering.OrderView;
import com.setupsworks.marunthagam.modules.sales.api.SalesmanLookup;
import com.setupsworks.marunthagam.modules.sales.api.SalesmanLookup.SalesmanRef;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Visits and the orders taken on them (MOB-02). A visit's id is made on the phone, so sending it again returns the first
 * one. An order is priced here, now; what the salesman showed the customer comes along, and if that changed the order is
 * held back for them to look at instead of being placed at another price.
 */
@Service
public class FieldVisitService {

    static final String ORDER = "ORDER";
    private static final String DRAFT = "DRAFT";
    /** A phone's clock may run a little ahead. */
    private static final Duration CLOCK_AHEAD = Duration.ofMinutes(10);

    /** {@code netRate} and {@code freeScheme}: what the customer was shown; netRate null when the phone had no price. */
    public record SeenLine(UUID itemId, String qty, BigDecimal netRate, String freeScheme) {
    }

    /** {@code outcome} null with lines: an order. */
    public record NewVisit(UUID id, UUID customerId, UUID branchId, Instant visitedAt, String outcome, String notes, boolean takenOffline,
            LocalDate expectedDate, List<SeenLine> lines) {
    }

    @Schema(name = "FieldPriceChange", description = "netRate per unit before GST as shown and as it is now")
    public record PriceChange(UUID itemId, String name, String seenNetRate, String netRate, String seenFreeScheme, String freeScheme) {
    }

    @Schema(name = "FieldOrderLine")
    public record OrderLine(String code, String name, String qty, String freeQty, String amount) {
    }

    @Schema(name = "FieldOrder", description = "status: SENT (waiting for the office), CONFIRMED or CANCELLED. lines: empty in a list")
    public record Order(UUID id, String orderNo, LocalDate expectedDate, String status, String reason, String total, int lineCount, List<OrderLine> lines) {
    }

    @Schema(name = "FieldVisit", description = "outcome: ORDER or a visit_outcome code. canWithdraw: your own order that the office hasn't answered")
    public record Visit(UUID id, UUID salesmanId, String salesmanName, UUID customerId, String customerName, Instant visitedAt, LocalDate visitDate,
            String outcome, String outcomeLabel, String notes, boolean takenOffline, boolean canWithdraw, Order order) {
    }

    @Schema(name = "FieldVisitPage")
    public record VisitPage(List<Visit> items, int page, int size, long totalItems, int totalPages) {
    }

    @Schema(name = "FieldTeamRow", description = "One salesman on one day. planned: customers whose route is visited that day. value: orders before GST, cancelled ones left out")
    public record TeamRow(UUID salesmanId, String salesmanName, int planned, int visited, int orders, String value) {
    }

    @Schema(name = "FieldTeam")
    public record Team(LocalDate date, List<TeamRow> salesmen) {
    }

    private final FieldAccess access;
    private final FieldSalesService prices;
    private final FieldVisitStore store;
    private final RetailerOrdering ordering;
    private final FieldSelling selling;
    private final SalesmanLookup salesmen;
    private final LookupLists lookups;
    private final AuditRecorder audit;
    private final FieldSalesProperties properties;
    private final Clock clock;

    FieldVisitService(FieldAccess access, FieldSalesService prices, FieldVisitStore store, RetailerOrdering ordering, FieldSelling selling,
            SalesmanLookup salesmen, LookupLists lookups, AuditRecorder audit, FieldSalesProperties properties, Clock clock) {
        this.access = access;
        this.prices = prices;
        this.store = store;
        this.ordering = ordering;
        this.selling = selling;
        this.salesmen = salesmen;
        this.lookups = lookups;
        this.audit = audit;
        this.properties = properties;
        this.clock = clock;
    }

    @Transactional
    public Visit record(NewVisit v) {
        SalesmanRef me = access.salesman();
        UUID tenantId = TenantContext.requireTenantId();
        store.lock(v.id());
        Row earlier = store.find(tenantId, v.id()).orElse(null);
        if (earlier != null) {
            if (!earlier.salesmanId().equals(me.id()) || !earlier.customerId().equals(v.customerId())) {
                throw idUsed();
            }
            return view(earlier, me.id(), true);
        }
        FieldCustomer customer = access.customer(me, v.customerId());
        Instant now = clock.instant();
        if (v.visitedAt().isAfter(now.plus(CLOCK_AHEAD)) || v.visitedAt().isBefore(now.minus(Duration.ofDays(properties.lateDays())))) {
            throw bad("FIELD_VISIT_TIME_INVALID", "A visit can be sent up to " + properties.lateDays()
                    + " days later. Check the date and time on your phone.", "visitedAt");
        }
        boolean order = v.lines() != null && !v.lines().isEmpty();
        String outcome = order ? ORDER : v.outcome();
        if (order ? v.outcome() != null && !ORDER.equals(v.outcome()) : !lookups.contains(FieldSalesService.OUTCOMES, outcome == null ? "" : outcome)) {
            throw bad("FIELD_OUTCOME_INVALID", "Choose how the visit ended.", "outcome");
        }
        String notes = v.notes() == null || v.notes().isBlank() ? null : v.notes().trim();
        UUID orderId = order ? place(v, notes) : null;
        UUID user = TenantContext.userId().orElse(null);
        try {
            store.insert(new FieldVisitStore.NewVisit(v.id(), tenantId, me.id(), customer.id(), v.visitedAt(),
                    LocalDate.ofInstant(v.visitedAt(), FieldSalesService.INDIA), outcome, notes, v.takenOffline(), orderId, user, now));
        } catch (DuplicateKeyException e) {
            throw idUsed();
        }
        Visit saved = view(store.find(tenantId, v.id()).orElseThrow(), me.id(), true);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.FIELD_VISIT, v.id(), me.name() + " visited " + customer.name() + ": "
                + (saved.order() == null ? saved.outcomeLabel() : "order " + saved.order().orderNo())));
        return saved;
    }

    /** {@code team}: every salesman's, for those who may see them; otherwise the signed-in salesman's own. */
    @Transactional(readOnly = true)
    public VisitPage list(boolean team, UUID salesmanId, UUID customerId, LocalDate from, LocalDate to, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID mine = null;
        if (team) {
            access.require(FieldAccess.TEAM);
        } else {
            mine = access.salesman().id();
        }
        if (from != null && to != null && from.isAfter(to)) {
            throw bad("FIELD_DATES_INVALID", "The From date must be on or before the To date.", "from");
        }
        FieldVisitStore.Filter f = new FieldVisitStore.Filter(team ? salesmanId : mine, customerId, from, to);
        List<Row> rows = store.page(tenantId, f, Math.multiplyExact(page, size), size);
        Map<UUID, OrderView> orders = selling.orders(tenantId, rows.stream().map(Row::orderId).filter(java.util.Objects::nonNull).toList());
        Map<String, String> labels = labels();
        UUID own = mine;
        long total = store.count(tenantId, f);
        return new VisitPage(rows.stream().map(r -> view(r, own, orders.get(r.orderId()), labels)).toList(), page, size, total,
                (int) ((total + size - 1) / size));
    }

    @Transactional(readOnly = true)
    public Visit get(UUID id) {
        SalesmanRef me = access.linked();
        return view(find(id, me), me == null ? null : me.id(), true);
    }

    /** Takes back an order the office hasn't answered. The visit stays, with its cancelled order. */
    @Transactional
    public Visit withdraw(UUID id, String reason) {
        SalesmanRef me = access.salesman();
        Row row = find(id, me);
        if (!row.salesmanId().equals(me.id())) {
            throw notFound();
        }
        if (row.orderId() == null || !ordering.withdraw(row.orderId(), reason.trim())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "FIELD_ORDER_ANSWERED",
                    "The office has already answered this order. Call them to change it.");
        }
        Visit after = view(row, me.id(), true);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.FIELD_VISIT, id, me.name() + " withdrew order " + after.order().orderNo()));
        return after;
    }

    @Transactional(readOnly = true)
    public Team team(LocalDate date) {
        access.require(FieldAccess.TEAM);
        UUID tenantId = TenantContext.requireTenantId();
        LocalDate day = date == null ? prices.today() : date;
        List<Row> rows = store.page(tenantId, new FieldVisitStore.Filter(null, null, day, day), 0, Integer.MAX_VALUE);
        Map<UUID, OrderView> orders = selling.orders(tenantId, rows.stream().map(Row::orderId).filter(java.util.Objects::nonNull).toList());
        List<TeamRow> out = new ArrayList<>();
        for (SalesmanRef s : salesmen.activeSalesmen(tenantId)) {
            List<Row> his = rows.stream().filter(r -> r.salesmanId().equals(s.id())).toList();
            List<OrderView> live = his.stream().map(r -> orders.get(r.orderId())).filter(o -> o != null && !"CANCELLED".equals(o.status())).toList();
            int weekday = day.getDayOfWeek().getValue();
            int planned = (int) selling.customersOf(tenantId, s.id()).stream().filter(c -> c.days().contains(weekday)).count();
            out.add(new TeamRow(s.id(), s.name(), planned, (int) his.stream().map(Row::customerId).distinct().count(), live.size(),
                    FieldSalesService.money(live.stream().map(OrderView::total).reduce(BigDecimal.ZERO, BigDecimal::add))));
        }
        return new Team(day, out);
    }

    // ------------------------------------------------------------------ helpers

    private UUID place(NewVisit v, String notes) {
        if (v.expectedDate() != null && v.expectedDate().isBefore(prices.today())) {
            throw bad("FIELD_DATE_PAST", "The date they need it by has passed. Choose today or a later date.", "expectedDate");
        }
        UUID branchId = access.branch(v.branchId());
        Priced now = prices.price(branchId, v.customerId(), v.lines().stream().map(l -> new AskLine(l.itemId(), l.qty())).toList());
        Map<UUID, SeenLine> seen = new HashMap<>();
        v.lines().forEach(l -> seen.put(l.itemId(), l));
        List<PriceChange> changes = new ArrayList<>();
        for (QuoteLine q : now.view().lines()) {
            Item i = q.item();
            SeenLine s = seen.get(i.itemId());
            if (q.problem() != null) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "FIELD_ITEM_NO_RATE", i.name()
                        + " has no rate for this customer. Remove it, or ask the office to put it on their price list.")
                        .setProperty("itemId", i.itemId().toString());
            }
            // Without a price on the phone the customer was told it follows, so there is nothing to compare.
            if (s.netRate() != null && (s.netRate().compareTo(new BigDecimal(i.netRate())) != 0
                    || !java.util.Objects.equals(blankToNull(s.freeScheme()), i.freeScheme()))) {
                changes.add(new PriceChange(i.itemId(), i.name(), FieldSalesService.money(s.netRate()), i.netRate(), blankToNull(s.freeScheme()), i.freeScheme()));
            }
        }
        if (!changes.isEmpty()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "FIELD_RATE_CHANGED",
                    "A rate or scheme changed since the customer saw it. Check the new prices with them and send again.").setProperty("changes", changes);
        }
        return ordering.place(RetailerOrdering.VISIT, branchId, v.customerId(), v.expectedDate(), notes, now.lines(), v.id()).id();
    }

    private Row find(UUID id, SalesmanRef me) {
        Row row = store.find(TenantContext.requireTenantId(), id).orElseThrow(FieldVisitService::notFound);
        boolean own = me != null && row.salesmanId().equals(me.id()) && access.may(FieldAccess.VISIT);
        if (!own && !access.may(FieldAccess.TEAM)) {
            access.require(FieldAccess.VISIT);
            throw notFound();
        }
        return row;
    }

    private Visit view(Row r, UUID ownSalesman, boolean withLines) {
        OrderView o = r.orderId() == null ? null : withLines ? ordering.order(r.customerId(), r.orderId()).orElse(null) : null;
        return view(r, ownSalesman, o, labels());
    }

    private static Visit view(Row r, UUID ownSalesman, OrderView o, Map<String, String> labels) {
        Order order = o == null ? null : new Order(o.id(), o.docNo(), o.expectedDate(), DRAFT.equals(o.status()) ? "SENT" : o.status(),
                o.cancelReason(), FieldSalesService.money(o.total()), o.lineCount(), o.lines().stream().map(l -> new OrderLine(l.itemCode(),
                        l.itemName(), FieldSalesService.plain(l.qty()), FieldSalesService.plain(l.freeQty()), FieldSalesService.money(l.amount()))).toList());
        return new Visit(r.id(), r.salesmanId(), r.salesmanName(), r.customerId(), r.customerName(), r.visitedAt(), r.visitDate(), r.outcome(),
                ORDER.equals(r.outcome()) ? "Order taken" : labels.getOrDefault(r.outcome(), r.outcome()), r.notes(), r.takenOffline(),
                o != null && DRAFT.equals(o.status()) && r.salesmanId().equals(ownSalesman), order);
    }

    private Map<String, String> labels() {
        Map<String, String> out = new HashMap<>();
        lookups.options(FieldSalesService.OUTCOMES).forEach(o -> out.put(o.code(), o.label()));
        return out;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s;
    }

    private static MarunthagamException bad(String code, String message, String field) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, code, message).setProperty("field", field);
    }

    private static MarunthagamException idUsed() {
        return new MarunthagamException(HttpStatus.CONFLICT, "FIELD_VISIT_ID_USED", "This visit can't be saved under that id. Record it again.");
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "FIELD_VISIT_NOT_FOUND", "This visit doesn't exist.");
    }
}
