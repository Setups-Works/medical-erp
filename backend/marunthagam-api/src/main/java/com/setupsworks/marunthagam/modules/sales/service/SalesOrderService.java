package com.setupsworks.marunthagam.modules.sales.service;

import com.setupsworks.marunthagam.modules.party.api.CustomerDues;
import com.setupsworks.marunthagam.modules.pricing.api.PriceListRates;
import com.setupsworks.marunthagam.modules.party.api.CustomerPriceList;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade.ItemRef;
import com.setupsworks.marunthagam.modules.inventory.api.StockReservations;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.inventory.api.ProhibitedStock;
import com.setupsworks.marunthagam.modules.party.api.CreditGate;
import com.setupsworks.marunthagam.modules.party.api.CustomerLookup;
import com.setupsworks.marunthagam.modules.party.api.PartyDiscounts;
import com.setupsworks.marunthagam.modules.party.api.CustomerLookup.CustomerRef;
import com.setupsworks.marunthagam.modules.sales.api.FieldSelling;
import com.setupsworks.marunthagam.modules.sales.api.RetailerOrdering;
import com.setupsworks.marunthagam.modules.sales.api.SalesOrderAnswered;
import com.setupsworks.marunthagam.modules.sales.domain.SalesOrderRules;
import com.setupsworks.marunthagam.modules.sales.domain.SalesOrderStatus;
import com.setupsworks.marunthagam.modules.sales.repository.SalesOrderStore;
import com.setupsworks.marunthagam.modules.sales.repository.SalesOrderStore.Header;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.modules.tenancy.api.FinancialYearLookup;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sales orders (WHS-01): what a customer or retailer asks for before the bill. Reading needs {@code sales.order.view};
 * creating, confirming and cancelling need {@code sales.order.manage}. Tenant from the token only.
 *
 * <p>Rules this task set itself (⚠ Prakalya to confirm; the list is also in the module AGENTS.md):
 * <ul>
 * <li>An order is DRAFT when created, can be CONFIRMED (needs at least one line, an active customer and the credit
 * check) and CANCELLED from DRAFT or CONFIRMED with a reason; a cancelled order is final. Nothing is deleted.
 * Only a DRAFT can be changed (customer, source, expected date, notes, lines), under every rule of a new order; its
 * number, branch and date stay. An order a retailer sent from their own Marunthagam is theirs: it is confirmed or cancelled,
 * never rewritten here.</li>
 * <li>The order date is today (injected Clock); the expected date, when given, is not before it. How it came in
 * ({@code source}) is one of the platform list {@code order_source}.</li>
 * <li>The customer must be an active customer or retailer of this tenant; a medicine must be active and not
 * discontinued; a medicine appears once per order; at most {@code meno.sales.order.max-lines} lines (200).</li>
 * <li>Price: the rate is the agreed rate before GST that the person enters (there is no selling price list master yet),
 * less the line discount, which may not exceed the customer's maximum discount (PRC-06); free quantity is a scheme
 * and costs nothing. Amount = qty x rate x (100 - discount%) / 100, 4 decimals half up. Not a tax document.</li>
 * <li>Credit check at confirm (PTY-07): what the customer owes on posted credit bills + their other confirmed orders +
 * this order's value (before GST) against their limit, through {@link CreditGate}; an active override lets this one
 * order through. Over the limit: 422 SALES_CREDIT_LIMIT_EXCEEDED. The exposure checked is kept on the order.</li>
 * <li>The number is the "SO" series of the order's branch and financial year (/admin/number-series), taken in the same
 * transaction as the order. The request may name a branch the person works at; left out, their only branch.</li>
 * <li>Idempotency-Key: the same key again returns the order the first call made (200) for the same customer; another
 * customer with a used key is COMMON_IDEMPOTENCY_MISMATCH (422).</li>
 * <li>Listing shows the orders of every branch of the tenant, not only the person's own.</li>
 * </ul>
 */
@Service
public class SalesOrderService {

    public static final String VIEW = "sales.order.view";
    public static final String MANAGE = "sales.order.manage";
    /** The number series document type (a platform list row added by V202612031600). */
    static final String DOC_TYPE = "SO";
    static final int MIN_SEARCH = 2;
    /** The platform list of ways an order reaches the business (V202612201200). */
    static final String SOURCE_LIST = "order_source";

    private final StockReservations reservations;
    private final SalesOrderStore store;
    private final CustomerLookup customers;
    private final CreditGate credit;
    private final CustomerDues dues;
    private final PartyDiscounts discounts;
    private final CustomerPriceList customerPriceLists;
    private final PriceListRates priceRates;
    private final DistributorRateService distributorRates;
    private final LookupLists lookups;
    private final CatalogFacade catalog;
    private final BranchDirectory branches;
    private final BranchAccess branchAccess;
    private final FinancialYearLookup years;
    private final NumberSeriesFacade numbers;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final SalesOrderProperties properties;
    private final Clock clock;
    private final ApplicationEventPublisher events;
    private final ProhibitedStock prohibited;

    SalesOrderService(StockReservations reservations, SalesOrderStore store, CustomerLookup customers, CreditGate credit, CustomerDues dues, PartyDiscounts discounts,
            CustomerPriceList customerPriceLists, PriceListRates priceRates, DistributorRateService distributorRates,
            LookupLists lookups, CatalogFacade catalog,
            BranchDirectory branches, BranchAccess branchAccess, FinancialYearLookup years, NumberSeriesFacade numbers,
            PermissionChecker permissions, AuditRecorder audit, SalesOrderProperties properties, Clock clock,
            ApplicationEventPublisher events, ProhibitedStock prohibited) {
        this.events = events;
        this.prohibited = prohibited;
        this.reservations = reservations;
        this.store = store;
        this.customers = customers;
        this.credit = credit;
        this.dues = dues;
        this.discounts = discounts;
        this.customerPriceLists = customerPriceLists;
        this.priceRates = priceRates;
        this.distributorRates = distributorRates;
        this.lookups = lookups;
        this.catalog = catalog;
        this.branches = branches;
        this.branchAccess = branchAccess;
        this.years = years;
        this.numbers = numbers;
        this.permissions = permissions;
        this.audit = audit;
        this.properties = properties;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ what the screens receive (money as text)

    @Schema(name = "SalesOrderSummary")
    public record OrderSummary(UUID id, UUID branchId, String branchName, String docNo, LocalDate docDate,
            UUID customerId, String customerName, String source, LocalDate expectedDate, String status, int lineCount,
            String subtotal, long version) {
    }

    /** API_GUIDELINES.md page envelope. */
    @Schema(name = "SalesOrderPage")
    public record OrderPage(List<OrderSummary> items, int page, int size, long totalItems, int totalPages) {
    }

    @Schema(name = "SalesOrderCustomer")
    public record OrderCustomer(UUID id, String code, String name) {
    }

    @Schema(name = "SalesOrderLine")
    public record OrderLine(int lineNo, UUID itemId, String itemCode, String itemName, String qty, String freeQty,
            String rate, String discountPct, String amount) {
    }

    @Schema(name = "SalesOrderDetail")
    public record OrderDetail(UUID id, UUID branchId, String branchName, UUID fyId, String docNo, LocalDate docDate,
            OrderCustomer customer, String source, LocalDate expectedDate, String notes, String status,
            String subtotal, String creditExposure, boolean creditOverrideUsed, Instant confirmedAt, Instant cancelledAt, String cancelReason, Instant createdAt, long version,
            List<OrderLine> lines) {
    }

    /** {@code replayed}: an earlier create with the same Idempotency-Key was returned. */
    public record Created(OrderDetail order, boolean replayed) {
    }

    @Schema(name = "SalesOrderBranchOption")
    public record BranchOption(UUID id, String name, String code, boolean headOffice) {
    }

    /** What the new-order screen needs: the branches the person may order for, the limits, the statuses. */
    @Schema(name = "SalesOrderOptions")
    public record OrderOptions(List<BranchOption> branches, int maxLines, int notesMaxLength, int reasonMaxLength,
            List<String> statuses, List<SourceOption> sources) {
    }

    @Schema(name = "SalesOrderSourceOption")
    public record SourceOption(String code, String label) {
    }

    /**
     * What the new-order screen shows once a customer is picked: their credit position (limit null = none set, so
     * nothing is checked) and their default and maximum discount (PRC-06), which the lines default from and obey.
     */
    @Schema(name = "SalesCustomerTerms")
    public record CustomerTerms(UUID customerId, String name, String creditLimit, String outstanding,
            String openOrders, String available, String discountPct, String maxDiscountPct, String priceListName) {
    }

    /** The rate on the customer's price list; both null when the group has no active list or the medicine is not on it. */
    public record CustomerRate(String priceListName, String rate, String companyDiscountPct, String source) {
    }

    public record NewLine(UUID itemId, String qty, String freeQty, String rate, String discountPct) {
    }

    public record NewOrder(UUID customerId, UUID branchId, String source, LocalDate expectedDate, String notes,
            List<NewLine> lines) {
    }

    /** What can change on a draft. The branch, number, year and order date stay. */
    public record ChangedOrder(UUID customerId, String source, LocalDate expectedDate, String notes,
            List<NewLine> lines) {
    }

    public record Filters(String status, UUID customerId, UUID branchId, String q, LocalDate from, LocalDate to, String source, boolean incoming) {
    }

    // ------------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public OrderPage list(Filters f, int page, int size) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        String search = f.q() == null ? null : f.q().trim().replaceAll("\\s+", " ");
        if (search != null && search.isEmpty()) {
            search = null;
        }
        if (search != null && search.length() < MIN_SEARCH) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_SEARCH_TOO_SHORT",
                    "Type at least " + MIN_SEARCH + " letters to search.");
        }
        if (f.from() != null && f.to() != null && f.from().isAfter(f.to())) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_ORDER_DATE_RANGE_INVALID",
                    "The 'from' date can't be after the 'to' date.");
        }
        String status = f.status() == null || f.status().isBlank() ? null : status(f.status()).name();
        List<String> sources = null;
        if (f.source() != null && !f.source().isBlank()) {
            sources = List.of(source(f.source()));
        } else if (f.incoming()) {
            sources = properties.incomingSources();
        }
        SalesOrderStore.Filter filter = new SalesOrderStore.Filter(status, f.customerId(), f.branchId(),
                search == null ? null : SalesOrderStore.likePattern(search), f.from(), f.to(), sources);
        long total = store.count(tenantId, filter);
        long offset = (long) page * size; // long maths: page * size from the query string must not wrap
        List<OrderSummary> rows = offset >= total ? List.of()
                : store.page(tenantId, filter, (int) offset, size).stream().map(SalesOrderService::summary).toList();
        return new OrderPage(rows, page, size, total, (int) ((total + size - 1) / size));
    }

    @Transactional(readOnly = true)
    public OrderDetail get(UUID id) {
        permissions.require(VIEW);
        return detail(TenantContext.requireTenantId(), find(TenantContext.requireTenantId(), id, false));
    }

    /** The ways an order can come in, and which of them the Retailer orders inbox treats as incoming (needs only sales.order.view). */
    @Transactional(readOnly = true)
    public List<IncomingSource> sources() {
        permissions.require(VIEW);
        return lookups.options(SOURCE_LIST).stream().map(o -> new IncomingSource(o.code(), o.label(), properties.incomingSources().contains(o.code()))).toList();
    }

    @Schema(name = "SalesOrderIncomingSource")
    public record IncomingSource(String code, String label, boolean incoming) {
    }

    @Transactional(readOnly = true)
    public OrderOptions options() {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        List<BranchSummary> usable = usableBranches(tenantId);
        return new OrderOptions(
                usable.stream().map(b -> new BranchOption(b.id(), b.name(), b.code(), b.headOffice())).toList(),
                properties.maxLines(), SalesOrderRules.NOTES_MAX, SalesOrderRules.REASON_MAX,
                Arrays.stream(SalesOrderStatus.values()).map(Enum::name).toList(),
                // An order sent from Marunthagam is made by the retailer's own order, never typed here.
                lookups.options(SOURCE_LIST).stream().filter(o -> !RetailerOrdering.ONLINE_SOURCES.contains(o.code())).map(o -> new SourceOption(o.code(), o.label())).toList());
    }

    // ------------------------------------------------------------------ writes

    @Transactional
    public Created create(NewOrder cmd, UUID idempotencyKey) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        typedSource(cmd.source());
        return insert(tenantId, cmd, idempotencyKey, () -> branch(tenantId, cmd.branchId()));
    }

    /** Every rule of a new order except who may make it and where, which the caller decides. */
    Created insert(UUID tenantId, NewOrder cmd, UUID idempotencyKey, java.util.function.Supplier<UUID> branchOf) {
        UUID userId = TenantContext.userId().orElse(null);
        if (idempotencyKey != null) {
            Header earlier = store.findByIdempotencyKey(tenantId, idempotencyKey).orElse(null);
            if (earlier != null) {
                return replay(tenantId, earlier, cmd);
            }
        }
        List<SalesOrderStore.NewLine> lines = checkLines(cmd.lines());
        CustomerRef customer = activeCustomer(tenantId, cmd.customerId());
        String source = source(cmd.source());
        checkDiscountCap(tenantId, customer.id(), lines);
        checkItems(cmd.lines());
        UUID branchId = branchOf.get();
        LocalDate docDate = LocalDate.now(clock);
        SalesOrderRules.checkExpectedDate(cmd.expectedDate(), docDate);
        UUID fyId = years.forBranchOn(branchId, docDate).orElseThrow(() -> new MarunthagamException(
                HttpStatus.UNPROCESSABLE_ENTITY, "SALES_ORDER_NO_FINANCIAL_YEAR",
                "There is no financial year for today's date. Ask the owner to set up the books.")).id();
        // A missing / inactive / used-up series is a 409 TENANCY_NUMBER_SERIES_* Problem with its own friendly text.
        String docNo = numbers.next(branchId, DOC_TYPE, fyId, null).number();
        BigDecimal subtotal = SalesOrderRules.subtotal(lines.stream().map(SalesOrderStore.NewLine::amount).toList());
        String notes = SalesOrderRules.clean(cmd.notes());
        UUID id;
        try {
            id = store.insert(new SalesOrderStore.NewOrder(tenantId, branchId, fyId, docNo, docDate, customer.id(),
                    source, cmd.expectedDate(), notes, subtotal, idempotencyKey, userId, clock.instant()), lines);
        } catch (DuplicateKeyException e) {
            // The same key arrived twice at the same moment: the unique index let one through, return that one.
            Header earlier = idempotencyKey == null ? null : store.findByIdempotencyKey(tenantId, idempotencyKey).orElse(null);
            if (earlier == null) {
                throw e;
            }
            return replay(tenantId, earlier, cmd);
        }
        Header created = find(tenantId, id, false);
        OrderDetail order = detail(tenantId, created);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.SALES_ORDER, id,
                "Sales order " + docNo + " to " + customer.name()).after(snapshot(order)));
        return new Created(order, false);
    }

    /** Rewrites a DRAFT order under every rule of a new one; amounts are worked out again here. */
    @Transactional
    public OrderDetail update(UUID id, ChangedOrder cmd, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Header order = find(tenantId, id, true);
        checkVersion(order, ifMatch);
        if (!status(order.status()).canConfirm()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "SALES_ORDER_NOT_DRAFT",
                    "Only a draft order can be changed. This one is " + order.status().toLowerCase(java.util.Locale.ROOT) + ".");
        }
        if (RetailerOrdering.ONLINE_SOURCES.contains(order.source())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "SALES_ORDER_FROM_RETAILER",
                    "The retailer sent this order, so it can't be changed here. Confirm it, or cancel it with a reason.");
        }
        List<SalesOrderStore.NewLine> lines = checkLines(cmd.lines());
        CustomerRef customer = activeCustomer(tenantId, cmd.customerId());
        String source = typedSource(cmd.source());
        checkDiscountCap(tenantId, customer.id(), lines);
        checkItems(cmd.lines());
        SalesOrderRules.checkExpectedDate(cmd.expectedDate(), order.docDate());
        OrderDetail before = detail(tenantId, order);
        store.updateDraft(tenantId, id, customer.id(), source, cmd.expectedDate(), SalesOrderRules.clean(cmd.notes()),
                SalesOrderRules.subtotal(lines.stream().map(SalesOrderStore.NewLine::amount).toList()), lines,
                TenantContext.userId().orElse(null), clock.instant());
        OrderDetail after = detail(tenantId, find(tenantId, id, false));
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SALES_ORDER, id,
                "Changed draft sales order " + order.docNo()).before(snapshot(before)).after(snapshot(after)));
        return after;
    }

    /** DRAFT to CONFIRMED. {@code ifMatch} is the version the screen last read. */
    @Transactional
    public OrderDetail confirm(UUID id, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Header order = find(tenantId, id, true);
        checkVersion(order, ifMatch);
        if (!status(order.status()).canConfirm()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "SALES_ORDER_NOT_DRAFT",
                    "Only a draft order can be confirmed. This one is " + order.status().toLowerCase() + ".");
        }
        if (order.lineCount() < 1) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_ORDER_NO_LINES",
                    "Add at least one medicine before confirming the order.");
        }
        activeCustomer(tenantId, order.customerId());
        // PTY-07 at the order: what they owe + their other confirmed orders + this one, against the limit. An active
        // override lets this one order through and is used up with it (and given back if this transaction fails).
        BigDecimal outstanding = dues.of(tenantId, order.customerId()).outstanding();
        BigDecimal promised = store.confirmedValue(tenantId, order.customerId(), id);
        CreditGate.Decision decision = credit.enforce(tenantId, order.customerId(), outstanding, promised,
                order.subtotal(), id);
        if (!decision.allowed()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_CREDIT_LIMIT_EXCEEDED",
                    decision.refusal(order.customerName()) + " Ask a manager for an override or reduce the order.");
        }
        UUID userId = TenantContext.userId().orElse(null);
        store.markConfirmed(tenantId, id, decision.exposure(), decision.overrideUsed(), userId, clock.instant());
        OrderDetail after = detail(tenantId, find(tenantId, id, false));
        // INV-17: a confirmed order claims its stock (free quantity included) until it is cancelled.
        reservations.reserve(tenantId, after.branchId(), StockReservations.SALES_ORDER, id, order.docNo(), after.lines().stream()
                .map(l -> new StockReservations.Claim(l.itemId(), new BigDecimal(l.qty()).add(l.freeQty() == null || l.freeQty().isBlank() ? BigDecimal.ZERO : new BigDecimal(l.freeQty())))).toList(), userId);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SALES_ORDER, id,
                "Confirmed sales order " + order.docNo()).before(statusSnapshot(order.status(), null, null))
                .after(statusSnapshot(after.status(), after.confirmedAt(), null)));
        events.publishEvent(new SalesOrderAnswered(tenantId, id, true, null));
        return after;
    }

    /** DRAFT or CONFIRMED to CANCELLED, with a reason; the order stays on record. */
    @Transactional
    public OrderDetail cancel(UUID id, String reasonText, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Header order = find(tenantId, id, true);
        checkVersion(order, ifMatch);
        if (!status(order.status()).canCancel()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "SALES_ORDER_NOT_CANCELLABLE",
                    "This order is already cancelled.");
        }
        String reason = SalesOrderRules.clean(reasonText);
        if (reason == null || reason.length() > SalesOrderRules.REASON_MAX) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_ORDER_REASON_INVALID",
                    "Say why you are cancelling, in up to " + SalesOrderRules.REASON_MAX + " characters.")
                    .setProperty("field", "reason");
        }
        UUID userId = TenantContext.userId().orElse(null);
        store.markCancelled(tenantId, id, reason, userId, clock.instant());
        reservations.release(tenantId, StockReservations.SALES_ORDER, id, "Order cancelled", userId);
        OrderDetail after = detail(tenantId, find(tenantId, id, false));
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SALES_ORDER, id,
                "Cancelled sales order " + order.docNo()).before(statusSnapshot(order.status(), null, null))
                .after(statusSnapshot(after.status(), null, reason)));
        events.publishEvent(new SalesOrderAnswered(tenantId, id, false, reason));
        return after;
    }

    /** Cancels a draft the retailer took back (MKT-03); false when it is no longer a draft. */
    boolean withdraw(UUID tenantId, UUID id, String reason) {
        Header order = find(tenantId, id, true);
        if (!status(order.status()).canConfirm()) {
            return false;
        }
        store.markCancelled(tenantId, id, reason, null, clock.instant());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SALES_ORDER, id,
                "Sales order " + order.docNo() + " was taken back before it was answered").before(statusSnapshot(order.status(), null, null))
                .after(statusSnapshot(SalesOrderStatus.CANCELLED.name(), null, reason)));
        return true;
    }

    /** The customer's credit position and discount terms, for the new-order screen. Needs sales.order.manage. */
    @Transactional(readOnly = true)
    public CustomerRate customerRate(UUID customerId, UUID itemId) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        // PRC-02 / PRC-03 / PRC-11: the list's explicit rate, else its margin rule; and the manufacturer's company discount as a default line discount.
        DistributorRateService.Result r = distributorRates.resolve(tenantId, customerId, itemId);
        return new CustomerRate(r.priceListName(), r.rate(), r.companyDiscountPct(), r.source());
    }

    @Transactional(readOnly = true)
    public CustomerTerms customerTerms(UUID customerId) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        CustomerRef customer = customers.find(tenantId, customerId).orElseThrow(() -> new MarunthagamException(
                HttpStatus.NOT_FOUND, "PARTY_CUSTOMER_NOT_FOUND", "This customer doesn't exist."));
        FieldSelling.Credit c = credit(tenantId, customerId);
        PartyDiscounts.Defaults dd = discounts.of(tenantId, customerId).orElse(null);
        return new CustomerTerms(customer.id(), customer.name(), c.limit() == null ? null : money(c.limit()), money(c.outstanding()),
                money(c.openOrders()), c.available() == null ? null : money(c.available()), dd == null || dd.discountPct() == null ? null : pct(dd.discountPct()),
                dd == null || dd.maxDiscountPct() == null ? null : pct(dd.maxDiscountPct()),
                customerPriceLists.priceListOf(tenantId, customerId)
                        .flatMap(id -> priceRates.name(tenantId, id)).orElse(null));
    }

    // ------------------------------------------------------------------ helpers

    /** What they owe, their confirmed orders and what is left of the limit. No permission check. */
    FieldSelling.Credit credit(UUID tenantId, UUID customerId) {
        BigDecimal outstanding = dues.of(tenantId, customerId).outstanding();
        BigDecimal open = store.confirmedValue(tenantId, customerId, new UUID(0, 0));
        // The limit is read through the gate with a zero bill: it reports the effective limit (own or group's).
        BigDecimal limit = credit.enforce(tenantId, customerId, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, null).limit();
        return new FieldSelling.Credit(limit, outstanding, open,
                limit == null ? null : limit.subtract(outstanding).subtract(open).max(BigDecimal.ZERO));
    }

    /** A source a person may choose: an online order comes only from the retailer's own order. */
    private String typedSource(String code) {
        String c = source(code);
        if (RetailerOrdering.ONLINE_SOURCES.contains(c)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_ORDER_SOURCE_INVALID",
                    "Choose how the order came in.").setProperty("field", "source");
        }
        return c;
    }

    private String source(String code) {
        String c = code == null ? "" : code.trim().toUpperCase(java.util.Locale.ROOT);
        if (!lookups.contains(SOURCE_LIST, c)) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_ORDER_SOURCE_INVALID",
                    "Choose how the order came in.").setProperty("field", "source");
        }
        return c;
    }

    /** A line may not take more discount than the customer's cap (PRC-06); no cap set means no limit. */
    private void checkDiscountCap(UUID tenantId, UUID customerId, List<SalesOrderStore.NewLine> lines) {
        BigDecimal cap = discounts.of(tenantId, customerId).map(PartyDiscounts.Defaults::maxDiscountPct).orElse(null);
        if (cap == null) {
            return;
        }
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).discountPct().compareTo(cap) > 0) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_ORDER_DISCOUNT_ABOVE_CAP",
                        "This customer's discount can't be more than " + pct(cap) + "%.")
                        .setProperty("field", "lines[" + i + "].discountPct");
            }
        }
    }

    private Created replay(UUID tenantId, Header earlier, NewOrder cmd) {
        if (!earlier.customerId().equals(cmd.customerId())) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "COMMON_IDEMPOTENCY_MISMATCH",
                    "This request was already used for a different sales order.");
        }
        return new Created(detail(tenantId, earlier), true);
    }

    /** Count, quantity, rate and duplicate checks (no database needed); returns the lines with amounts worked out. */
    private List<SalesOrderStore.NewLine> checkLines(List<NewLine> lines) {
        if (lines == null || lines.isEmpty()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_ORDER_LINES_REQUIRED",
                    "Add at least one medicine to the order.").setProperty("field", "lines");
        }
        if (lines.size() > properties.maxLines()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_ORDER_TOO_MANY_LINES",
                    "An order can have at most " + properties.maxLines() + " medicines. Split it into two orders.")
                    .setProperty("field", "lines");
        }
        Set<UUID> seen = new java.util.HashSet<>();
        List<SalesOrderStore.NewLine> out = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            NewLine l = lines.get(i);
            BigDecimal qty = SalesOrderRules.qty(l.qty(), "lines[" + i + "].qty");
            BigDecimal free = SalesOrderRules.freeQty(l.freeQty(), "lines[" + i + "].freeQty");
            BigDecimal rate = SalesOrderRules.rate(l.rate(), "lines[" + i + "].rate");
            BigDecimal discount = SalesOrderRules.discount(l.discountPct(), "lines[" + i + "].discountPct");
            if (l.itemId() == null || !seen.add(l.itemId())) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_ORDER_DUPLICATE_ITEM",
                        "This medicine is already on the order. Change its quantity instead.")
                        .setProperty("field", "lines[" + i + "].itemId");
            }
            out.add(new SalesOrderStore.NewLine(l.itemId(), qty, free, rate, discount,
                    SalesOrderRules.amount(qty, rate, discount)));
        }
        return out;
    }

    private void checkItems(List<NewLine> lines) {
        List<ProhibitedStock.Entry> listed = prohibited.active(TenantContext.requireTenantId(),
                lines.stream().map(NewLine::itemId).distinct().toList());
        for (int i = 0; i < lines.size(); i++) {
            String field = "lines[" + i + "].itemId";
            ItemRef item = catalog.findItem(lines.get(i).itemId()).orElseThrow(() -> new MarunthagamException(
                    HttpStatus.NOT_FOUND, "SALES_ORDER_ITEM_NOT_FOUND", "This medicine doesn't exist.")
                    .setProperty("field", field));
            if (!item.active()) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_ORDER_ITEM_INACTIVE",
                        item.name() + " is not active, so it can't be ordered.").setProperty("field", field);
            }
            if (item.discontinued()) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "CATALOG_ITEM_DISCONTINUED",
                        item.name() + " is discontinued, so it can't be ordered.").setProperty("field", field);
            }
            ProhibitedStock.covering(listed, item.id(), null).ifPresent(e -> {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "INVENTORY_ITEM_PROHIBITED",
                        item.name() + " " + e.reason() + ", so it can't be ordered.").setProperty("field", field);
            });
        }
    }

    private CustomerRef activeCustomer(UUID tenantId, UUID customerId) {
        CustomerRef s = customers.find(tenantId, customerId).orElseThrow(() -> new MarunthagamException(
                HttpStatus.NOT_FOUND, "PARTY_CUSTOMER_NOT_FOUND", "This customer doesn't exist."));
        if (!s.active()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_ORDER_CUSTOMER_INACTIVE",
                    s.name() + " is not active, so you can't take an order from them.");
        }
        return s;
    }

    List<BranchSummary> usableBranches(UUID tenantId) {
        List<BranchSummary> all = branches.branches(tenantId);
        Set<UUID> usable = branchAccess.usable(tenantId, TenantContext.userId().orElse(null),
                all.stream().map(BranchSummary::id).toList());
        return all.stream().filter(b -> usable.contains(b.id())).toList();
    }

    /** The branch asked for when the person works there, else their only branch. */
    private UUID branch(UUID tenantId, UUID wanted) {
        List<BranchSummary> usable = usableBranches(tenantId);
        if (wanted != null) {
            return usable.stream().map(BranchSummary::id).filter(wanted::equals).findFirst().orElseThrow(
                    () -> new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_ORDER_BRANCH_INVALID",
                            "Choose one of the branches you work at.").setProperty("field", "branchId"));
        }
        if (usable.size() == 1) {
            return usable.get(0).id();
        }
        if (usable.isEmpty()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_ORDER_NO_BRANCH",
                    "You are not assigned to a branch yet. Ask the owner to add you to one.");
        }
        throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_ORDER_BRANCH_REQUIRED",
                "Choose the branch this order is for.").setProperty("field", "branchId");
    }

    private Header find(UUID tenantId, UUID id, boolean forUpdate) {
        return store.find(tenantId, id, forUpdate).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "SALES_ORDER_NOT_FOUND", "This sales order doesn't exist."));
    }

    private static void checkVersion(Header order, String ifMatch) {
        if (Versions.fromIfMatch(ifMatch) != order.version()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
    }

    private static SalesOrderStatus status(String text) {
        try {
            return SalesOrderStatus.valueOf(text.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_ORDER_STATUS_INVALID",
                    "Status must be one of " + Arrays.stream(SalesOrderStatus.values()).map(Enum::name)
                            .collect(Collectors.joining(", ")) + ".").setProperty("field", "status");
        }
    }

    private OrderDetail detail(UUID tenantId, Header h) {
        List<OrderLine> lines = store.lines(tenantId, h.id()).stream()
                .map(l -> new OrderLine(l.lineNo(), l.itemId(), l.itemCode(), l.itemName(), qty(l.qty()),
                        qty(l.freeQty()), money(l.rate()), pct(l.discountPct()), money(l.amount())))
                .toList();
        return new OrderDetail(h.id(), h.branchId(), h.branchName(), h.fyId(), h.docNo(), h.docDate(),
                new OrderCustomer(h.customerId(), h.customerCode(), h.customerName()), h.source(), h.expectedDate(),
                h.notes(), h.status(), money(h.subtotal()), h.creditExposure() == null ? null : money(h.creditExposure()),
                h.creditOverrideUsed(), h.confirmedAt(), h.cancelledAt(), h.cancelReason(), h.createdAt(),
                h.version(), lines);
    }

    private static OrderSummary summary(Header h) {
        return new OrderSummary(h.id(), h.branchId(), h.branchName(), h.docNo(), h.docDate(), h.customerId(),
                h.customerName(), h.source(), h.expectedDate(), h.status(), h.lineCount(), money(h.subtotal()), h.version());
    }

    private static String money(BigDecimal v) {
        return v.setScale(SalesOrderRules.MONEY_SCALE, java.math.RoundingMode.HALF_UP).toPlainString();
    }

    private static String pct(BigDecimal v) {
        return v.setScale(SalesOrderRules.PCT_SCALE, java.math.RoundingMode.HALF_UP).toPlainString();
    }

    private static String qty(BigDecimal v) {
        return v.setScale(SalesOrderRules.QTY_SCALE, java.math.RoundingMode.HALF_UP).toPlainString();
    }

    private static Map<String, Object> snapshot(OrderDetail o) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("docNo", o.docNo());
        m.put("status", o.status());
        m.put("branchId", o.branchId().toString());
        m.put("customerId", o.customer().id().toString());
        m.put("source", o.source());
        m.put("docDate", o.docDate().toString());
        m.put("expectedDate", o.expectedDate() == null ? null : o.expectedDate().toString());
        m.put("subtotal", o.subtotal());
        List<Map<String, String>> lines = new ArrayList<>();
        for (OrderLine l : o.lines()) {
            Map<String, String> line = new LinkedHashMap<>();
            line.put("itemId", l.itemId().toString());
            line.put("qty", l.qty());
            line.put("freeQty", l.freeQty());
            line.put("rate", l.rate());
            line.put("discountPct", l.discountPct());
            line.put("amount", l.amount());
            lines.add(line);
        }
        m.put("lines", lines);
        return m;
    }

    private static Map<String, Object> statusSnapshot(String status, Instant confirmedAt, String reason) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("status", status);
        if (confirmedAt != null) {
            m.put("confirmedAt", confirmedAt.toString());
        }
        if (reason != null) {
            m.put("cancelReason", reason);
        }
        return m;
    }
}
