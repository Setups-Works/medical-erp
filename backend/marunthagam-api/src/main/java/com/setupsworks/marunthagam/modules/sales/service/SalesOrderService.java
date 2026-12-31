package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade.ItemRef;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.inventory.api.ProhibitedStock;
import com.setupsworks.marunthagam.modules.inventory.api.StockReservations;
import com.setupsworks.marunthagam.modules.party.api.CreditGate;
import com.setupsworks.marunthagam.modules.party.api.CustomerDues;
import com.setupsworks.marunthagam.modules.party.api.CustomerLookup;
import com.setupsworks.marunthagam.modules.party.api.CustomerLookup.CustomerRef;
import com.setupsworks.marunthagam.modules.party.api.CustomerPriceList;
import com.setupsworks.marunthagam.modules.party.api.PartyDiscounts;
import com.setupsworks.marunthagam.modules.pricing.api.PriceListRates;
import com.setupsworks.marunthagam.modules.sales.api.FieldSelling;
import com.setupsworks.marunthagam.modules.sales.api.RetailerOrdering;
import com.setupsworks.marunthagam.modules.sales.api.SalesOrderAnswered;
import com.setupsworks.marunthagam.modules.sales.domain.SaleBranch;
import com.setupsworks.marunthagam.modules.sales.domain.SaleItem;
import com.setupsworks.marunthagam.modules.sales.domain.SaleParty;
import com.setupsworks.marunthagam.modules.sales.domain.SalesOrder;
import com.setupsworks.marunthagam.modules.sales.domain.SalesOrderRules;
import com.setupsworks.marunthagam.modules.sales.domain.SalesOrderStatus;
import com.setupsworks.marunthagam.modules.sales.dto.request.SalesOrderCancelRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.SalesOrderCreateRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.SalesOrderFilter;
import com.setupsworks.marunthagam.modules.sales.dto.request.SalesOrderLineRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.SalesOrderUpdateRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.DistributorRateResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesCustomerRateResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesCustomerTermsResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesOrderBranchResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesOrderDetailResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesOrderIncomingSourceResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesOrderLineResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesOrderOptionsResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesOrderPageResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesOrderSourceResponse;
import com.setupsworks.marunthagam.modules.sales.mapper.SalesOrderMapper;
import com.setupsworks.marunthagam.modules.sales.mapper.SalesText;
import com.setupsworks.marunthagam.modules.sales.repository.SaleReferences;
import com.setupsworks.marunthagam.modules.sales.repository.SalesOrderRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.modules.tenancy.api.FinancialYearLookup;
import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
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

    /** The number series document type (a platform list row added by V202612031600). */
    static final String DOC_TYPE = "SO";
    static final int MIN_SEARCH = 2;
    private static final UUID NO_ID = new UUID(0, 0);
    /** The end of a date range nobody closed. */
    private static final LocalDate LAST_DAY = LocalDate.of(9999, 12, 31);
    /** The platform list of ways an order reaches the business (V202612201200). */
    static final String SOURCE_LIST = "order_source";

    private final StockReservations reservations;
    private final SalesOrderRepository orders;
    private final SalesOrderMapper mapper;
    private final SaleReferences references;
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
    private final AuditRecorder audit;
    private final SalesOrderProperties properties;
    private final Clock clock;
    private final ApplicationEventPublisher events;
    private final ProhibitedStock prohibited;

    SalesOrderService(StockReservations reservations, SalesOrderRepository orders, SalesOrderMapper mapper, SaleReferences references, CustomerLookup customers, CreditGate credit, CustomerDues dues, PartyDiscounts discounts,
            CustomerPriceList customerPriceLists, PriceListRates priceRates, DistributorRateService distributorRates,
            LookupLists lookups, CatalogFacade catalog,
            BranchDirectory branches, BranchAccess branchAccess, FinancialYearLookup years, NumberSeriesFacade numbers,
            AuditRecorder audit, SalesOrderProperties properties, Clock clock,
            ApplicationEventPublisher events, ProhibitedStock prohibited) {
        this.events = events;
        this.prohibited = prohibited;
        this.reservations = reservations;
        this.orders = orders;
        this.mapper = mapper;
        this.references = references;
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
        this.audit = audit;
        this.properties = properties;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ what the screens receive (money as text)

    /** {@code replayed}: an earlier create with the same Idempotency-Key was returned. */
    public record Created(SalesOrderDetailResponse order, boolean replayed) {
    }

    // ------------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public SalesOrderPageResponse list(SalesOrderFilter f, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        String search = f.q() == null ? null : f.q().trim().replaceAll("\\s+", " ");
        if (search != null && search.isEmpty()) {
            search = null;
        }
        if (search != null && search.length() < MIN_SEARCH) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_SEARCH_TOO_SHORT",
                    "Type at least " + MIN_SEARCH + " letters to search.");
        }
        if (f.from() != null && f.to() != null && f.from().isAfter(f.to())) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_ORDER_DATE_RANGE_INVALID",
                    "The 'from' date can't be after the 'to' date.");
        }
        List<SalesOrderStatus> states = f.status() == null || f.status().isBlank() ? List.of(SalesOrderStatus.values()) : List.of(status(f.status()));
        List<String> sources = f.source() != null && !f.source().isBlank() ? List.of(source(f.source()))
                : f.incoming() ? properties.incomingSources() : null;
        Page<SalesOrder> found = orders.search(tenantId, new SalesOrderRepository.Filter(states, f.customerId() == null, orNone(f.customerId()),
                f.branchId() == null, orNone(f.branchId()), search == null ? "%" : SearchText.contains(search),
                f.from() == null ? LocalDate.EPOCH : f.from(), f.to() == null ? LAST_DAY : f.to(),
                sources == null, sources == null ? List.of() : sources), Paging.at(page, size));
        return new SalesOrderPageResponse(found.map(mapper::toSummary).getContent(), page, size, found.getTotalElements(), found.getTotalPages());
    }

    private static UUID orNone(UUID id) {
        return id == null ? NO_ID : id;
    }

    @Transactional(readOnly = true)
    public SalesOrderDetailResponse get(UUID id) {
        return mapper.toDetail(find(TenantContext.requireTenantId(), id));
    }

    /** The ways an order can come in, and which of them the Retailer orders inbox treats as incoming (needs only sales.order.view). */
    @Transactional(readOnly = true)
    public List<SalesOrderIncomingSourceResponse> sources() {
        return lookups.options(SOURCE_LIST).stream().map(o -> new SalesOrderIncomingSourceResponse(o.code(), o.label(), properties.incomingSources().contains(o.code()))).toList();
    }

    @Transactional(readOnly = true)
    public SalesOrderOptionsResponse options() {
        UUID tenantId = TenantContext.requireTenantId();
        List<BranchSummary> usable = usableBranches(tenantId);
        return new SalesOrderOptionsResponse(
                usable.stream().map(b -> new SalesOrderBranchResponse(b.id(), b.name(), b.code(), b.headOffice())).toList(),
                properties.maxLines(), SalesOrderRules.NOTES_MAX, SalesOrderRules.REASON_MAX,
                Arrays.stream(SalesOrderStatus.values()).map(Enum::name).toList(),
                // An order sent from Marunthagam is made by the retailer's own order, never typed here.
                lookups.options(SOURCE_LIST).stream().filter(o -> !RetailerOrdering.ONLINE_SOURCES.contains(o.code())).map(o -> new SalesOrderSourceResponse(o.code(), o.label())).toList());
    }

    // ------------------------------------------------------------------ writes

    @Transactional
    public Created create(SalesOrderCreateRequest cmd, UUID idempotencyKey) {
        UUID tenantId = TenantContext.requireTenantId();
        typedSource(cmd.source());
        return insert(tenantId, cmd, idempotencyKey, () -> branch(tenantId, cmd.branchId()));
    }

    /** Every rule of a new order except who may make it and where, which the caller decides. */
    Created insert(UUID tenantId, SalesOrderCreateRequest cmd, UUID idempotencyKey, Supplier<UUID> branchOf) {
        UUID userId = TenantContext.userId().orElse(null);
        if (idempotencyKey != null) {
            // The same key sent twice at the same moment waits here, then gets the order the first one made.
            orders.lockKey("sales-order:" + tenantId + ":" + idempotencyKey);
            SalesOrder earlier = orders.findByTenantIdAndIdempotencyKey(tenantId, idempotencyKey).orElse(null);
            if (earlier != null) {
                return replay(earlier, cmd);
            }
        }
        List<SalesOrder.Line> lines = checkLines(cmd.lines());
        CustomerRef customer = activeCustomer(tenantId, cmd.customerId());
        String source = source(cmd.source());
        checkDiscountCap(tenantId, customer.id(), lines);
        checkItems(cmd.lines());
        UUID branchId = branchOf.get();
        LocalDate docDate = LocalDate.now(clock);
        SalesOrderRules.checkExpectedDate(cmd.expectedDate(), docDate);
        UUID fyId = years.forBranchOn(branchId, docDate).orElseThrow(() -> new MarunthagamException(
                ErrorKind.RULE_VIOLATION, "SALES_ORDER_NO_FINANCIAL_YEAR",
                "There is no financial year for today's date. Ask the owner to set up the books.")).id();
        // A missing / inactive / used-up series is a 409 TENANCY_NUMBER_SERIES_* Problem with its own friendly text.
        String docNo = numbers.next(branchId, DOC_TYPE, fyId, null).number();
        SalesOrder made = orders.saveAndFlush(new SalesOrder(tenantId, new SalesOrder.Number(references.of(SaleBranch.class, branchId), fyId, docNo, docDate, idempotencyKey),
                content(customer, source, cmd.expectedDate(), cmd.notes(), lines), userId, clock.instant()));
        SalesOrderDetailResponse order = mapper.toDetail(made);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.SALES_ORDER, made.getId(),
                "Sales order " + docNo + " to " + customer.name()).after(snapshot(order)));
        return new Created(order, false);
    }

    private SalesOrder.Content content(CustomerRef customer, String source, LocalDate expected, String notes, List<SalesOrder.Line> lines) {
        return new SalesOrder.Content(references.of(SaleParty.class, customer.id()), source, expected, SalesOrderRules.clean(notes), lines);
    }

    /** Rewrites a DRAFT order under every rule of a new one; amounts are worked out again here. */
    @Transactional
    public SalesOrderDetailResponse update(UUID id, SalesOrderUpdateRequest cmd, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        SalesOrder order = held(tenantId, id);
        checkVersion(order, version);
        if (!order.getStatus().canConfirm()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "SALES_ORDER_NOT_DRAFT",
                    "Only a draft order can be changed. This one is " + order.getStatus().name().toLowerCase(Locale.ROOT) + ".");
        }
        if (RetailerOrdering.ONLINE_SOURCES.contains(order.getSource())) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "SALES_ORDER_FROM_RETAILER",
                    "The retailer sent this order, so it can't be changed here. Confirm it, or cancel it with a reason.");
        }
        List<SalesOrder.Line> lines = checkLines(cmd.lines());
        CustomerRef customer = activeCustomer(tenantId, cmd.customerId());
        String source = typedSource(cmd.source());
        checkDiscountCap(tenantId, customer.id(), lines);
        checkItems(cmd.lines());
        SalesOrderRules.checkExpectedDate(cmd.expectedDate(), order.getDocDate());
        SalesOrderDetailResponse before = mapper.toDetail(order);
        order.removeLines();
        orders.flush();
        order.change(content(customer, source, cmd.expectedDate(), cmd.notes(), lines), TenantContext.userId().orElse(null), clock.instant());
        orders.flush();
        SalesOrderDetailResponse after = mapper.toDetail(order);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SALES_ORDER, id,
                "Changed draft sales order " + order.getDocNo()).before(snapshot(before)).after(snapshot(after)));
        return after;
    }

    /** DRAFT to CONFIRMED. {@code ifMatch} is the version the screen last read. */
    @Transactional
    public SalesOrderDetailResponse confirm(UUID id, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        SalesOrder order = held(tenantId, id);
        checkVersion(order, version);
        if (!order.getStatus().canConfirm()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "SALES_ORDER_NOT_DRAFT",
                    "Only a draft order can be confirmed. This one is " + order.getStatus().name().toLowerCase(Locale.ROOT) + ".");
        }
        if (order.getLines().isEmpty()) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "SALES_ORDER_NO_LINES",
                    "Add at least one medicine before confirming the order.");
        }
        activeCustomer(tenantId, order.getCustomerId());
        // PTY-07 at the order: what they owe + their other confirmed orders + this one, against the limit. An active
        // override lets this one order through and is used up with it (and given back if this transaction fails).
        BigDecimal outstanding = dues.of(tenantId, order.getCustomerId()).outstanding();
        BigDecimal promised = orders.sumConfirmed(tenantId, order.getCustomerId(), id);
        CreditGate.Decision decision = credit.enforce(tenantId, order.getCustomerId(), outstanding, promised,
                order.getSubtotal(), id);
        if (!decision.allowed()) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "SALES_CREDIT_LIMIT_EXCEEDED",
                    decision.refusal(order.getCustomerName()) + " Ask a manager for an override or reduce the order.");
        }
        UUID userId = TenantContext.userId().orElse(null);
        Map<String, Object> before = statusSnapshot(order.getStatus().name(), null, null);
        order.confirm(decision.exposure(), decision.overrideUsed(), userId, clock.instant());
        orders.flush();
        SalesOrderDetailResponse after = mapper.toDetail(order);
        // INV-17: a confirmed order claims its stock (free quantity included) until it is cancelled.
        reservations.reserve(tenantId, after.branchId(), StockReservations.SALES_ORDER, id, order.getDocNo(), order.getLines().stream()
                .map(l -> new StockReservations.Claim(l.getItemId(), l.getQty().add(l.getFreeQty()))).toList(), userId);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SALES_ORDER, id,
                "Confirmed sales order " + order.getDocNo()).before(before)
                .after(statusSnapshot(after.status(), after.confirmedAt(), null)));
        events.publishEvent(new SalesOrderAnswered(tenantId, id, true, null));
        return after;
    }

    /** DRAFT or CONFIRMED to CANCELLED, with a reason; the order stays on record. */
    @Transactional
    public SalesOrderDetailResponse cancel(UUID id, SalesOrderCancelRequest in, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        SalesOrder order = held(tenantId, id);
        checkVersion(order, version);
        if (!order.getStatus().canCancel()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "SALES_ORDER_NOT_CANCELLABLE",
                    "This order is already cancelled.");
        }
        String reason = SalesOrderRules.clean(in.reason());
        if (reason == null || reason.length() > SalesOrderRules.REASON_MAX) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_ORDER_REASON_INVALID",
                    "Say why you are cancelling, in up to " + SalesOrderRules.REASON_MAX + " characters.")
                    .setProperty("field", "reason");
        }
        UUID userId = TenantContext.userId().orElse(null);
        Map<String, Object> before = statusSnapshot(order.getStatus().name(), null, null);
        order.cancel(reason, userId, clock.instant());
        orders.flush();
        reservations.release(tenantId, StockReservations.SALES_ORDER, id, "Order cancelled", userId);
        SalesOrderDetailResponse after = mapper.toDetail(order);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SALES_ORDER, id,
                "Cancelled sales order " + order.getDocNo()).before(before)
                .after(statusSnapshot(after.status(), null, reason)));
        events.publishEvent(new SalesOrderAnswered(tenantId, id, false, reason));
        return after;
    }

    /** Cancels a draft the retailer took back (MKT-03); false when it is no longer a draft. */
    boolean withdraw(UUID tenantId, UUID id, String reason) {
        SalesOrder order = held(tenantId, id);
        if (!order.getStatus().canConfirm()) {
            return false;
        }
        Map<String, Object> before = statusSnapshot(order.getStatus().name(), null, null);
        order.cancel(reason, null, clock.instant());
        orders.flush();
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SALES_ORDER, id,
                "Sales order " + order.getDocNo() + " was taken back before it was answered").before(before)
                .after(statusSnapshot(SalesOrderStatus.CANCELLED.name(), null, reason)));
        return true;
    }

    /** The customer's credit position and discount terms, for the new-order screen. Needs sales.order.manage. */
    @Transactional(readOnly = true)
    public SalesCustomerRateResponse customerRate(UUID customerId, UUID itemId) {
        UUID tenantId = TenantContext.requireTenantId();
        // PRC-02 / PRC-03 / PRC-11: the list's explicit rate, else its margin rule; and the manufacturer's company discount as a default line discount.
        DistributorRateResponse r = distributorRates.resolve(tenantId, customerId, itemId);
        return new SalesCustomerRateResponse(r.priceListName(), r.rate(), r.companyDiscountPct(), r.source());
    }

    @Transactional(readOnly = true)
    public SalesCustomerTermsResponse customerTerms(UUID customerId) {
        UUID tenantId = TenantContext.requireTenantId();
        CustomerRef customer = customers.find(tenantId, customerId).orElseThrow(() -> new MarunthagamException(
                ErrorKind.NOT_FOUND, "PARTY_CUSTOMER_NOT_FOUND", "This customer doesn't exist."));
        FieldSelling.Credit c = credit(tenantId, customerId);
        PartyDiscounts.Defaults dd = discounts.of(tenantId, customerId).orElse(null);
        return new SalesCustomerTermsResponse(customer.id(), customer.name(), c.limit() == null ? null : money(c.limit()), money(c.outstanding()),
                money(c.openOrders()), c.available() == null ? null : money(c.available()), dd == null || dd.discountPct() == null ? null : pct(dd.discountPct()),
                dd == null || dd.maxDiscountPct() == null ? null : pct(dd.maxDiscountPct()),
                customerPriceLists.priceListOf(tenantId, customerId)
                        .flatMap(id -> priceRates.name(tenantId, id)).orElse(null));
    }

    // ------------------------------------------------------------------ helpers

    /** What they owe, their confirmed orders and what is left of the limit. No permission check. */
    FieldSelling.Credit credit(UUID tenantId, UUID customerId) {
        BigDecimal outstanding = dues.of(tenantId, customerId).outstanding();
        BigDecimal open = orders.sumConfirmed(tenantId, customerId, NO_ID);
        // The limit is read through the gate with a zero bill: it reports the effective limit (own or group's).
        BigDecimal limit = credit.enforce(tenantId, customerId, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, null).limit();
        return new FieldSelling.Credit(limit, outstanding, open,
                limit == null ? null : limit.subtract(outstanding).subtract(open).max(BigDecimal.ZERO));
    }

    /** A source a person may choose: an online order comes only from the retailer's own order. */
    private String typedSource(String code) {
        String c = source(code);
        if (RetailerOrdering.ONLINE_SOURCES.contains(c)) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_ORDER_SOURCE_INVALID",
                    "Choose how the order came in.").setProperty("field", "source");
        }
        return c;
    }

    private String source(String code) {
        String c = code == null ? "" : code.trim().toUpperCase(Locale.ROOT);
        if (!lookups.contains(SOURCE_LIST, c)) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_ORDER_SOURCE_INVALID",
                    "Choose how the order came in.").setProperty("field", "source");
        }
        return c;
    }

    /** A line may not take more discount than the customer's cap (PRC-06); no cap set means no limit. */
    private void checkDiscountCap(UUID tenantId, UUID customerId, List<SalesOrder.Line> lines) {
        BigDecimal cap = discounts.of(tenantId, customerId).map(PartyDiscounts.Defaults::maxDiscountPct).orElse(null);
        if (cap == null) {
            return;
        }
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).discountPct().compareTo(cap) > 0) {
                throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "SALES_ORDER_DISCOUNT_ABOVE_CAP",
                        "This customer's discount can't be more than " + pct(cap) + "%.")
                        .setProperty("field", "lines[" + i + "].discountPct");
            }
        }
    }

    private Created replay(SalesOrder earlier, SalesOrderCreateRequest cmd) {
        if (!earlier.getCustomerId().equals(cmd.customerId())) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "COMMON_IDEMPOTENCY_MISMATCH",
                    "This request was already used for a different sales order.");
        }
        return new Created(mapper.toDetail(earlier), true);
    }

    /** Count, quantity, rate and duplicate checks (no database needed); returns the lines with amounts worked out. */
    private List<SalesOrder.Line> checkLines(List<SalesOrderLineRequest> lines) {
        if (lines == null || lines.isEmpty()) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_ORDER_LINES_REQUIRED",
                    "Add at least one medicine to the order.").setProperty("field", "lines");
        }
        if (lines.size() > properties.maxLines()) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_ORDER_TOO_MANY_LINES",
                    "An order can have at most " + properties.maxLines() + " medicines. Split it into two orders.")
                    .setProperty("field", "lines");
        }
        Set<UUID> seen = new HashSet<>();
        List<SalesOrder.Line> out = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            SalesOrderLineRequest l = lines.get(i);
            BigDecimal qty = SalesOrderRules.qty(l.qty(), "lines[" + i + "].qty");
            BigDecimal free = SalesOrderRules.freeQty(l.freeQty(), "lines[" + i + "].freeQty");
            BigDecimal rate = SalesOrderRules.rate(l.rate(), "lines[" + i + "].rate");
            BigDecimal discount = SalesOrderRules.discount(l.discountPct(), "lines[" + i + "].discountPct");
            if (l.itemId() == null || !seen.add(l.itemId())) {
                throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "SALES_ORDER_DUPLICATE_ITEM",
                        "This medicine is already on the order. Change its quantity instead.")
                        .setProperty("field", "lines[" + i + "].itemId");
            }
            out.add(new SalesOrder.Line(references.of(SaleItem.class, l.itemId()), qty, free, rate, discount,
                    SalesOrderRules.amount(qty, rate, discount)));
        }
        return out;
    }

    private void checkItems(List<SalesOrderLineRequest> lines) {
        List<ProhibitedStock.Entry> listed = prohibited.active(TenantContext.requireTenantId(),
                lines.stream().map(SalesOrderLineRequest::itemId).distinct().toList());
        for (int i = 0; i < lines.size(); i++) {
            String field = "lines[" + i + "].itemId";
            ItemRef item = catalog.findItem(lines.get(i).itemId()).orElseThrow(() -> new MarunthagamException(
                    ErrorKind.NOT_FOUND, "SALES_ORDER_ITEM_NOT_FOUND", "This medicine doesn't exist.")
                    .setProperty("field", field));
            if (!item.active()) {
                throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "SALES_ORDER_ITEM_INACTIVE",
                        item.name() + " is not active, so it can't be ordered.").setProperty("field", field);
            }
            if (item.discontinued()) {
                throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "CATALOG_ITEM_DISCONTINUED",
                        item.name() + " is discontinued, so it can't be ordered.").setProperty("field", field);
            }
            ProhibitedStock.covering(listed, item.id(), null).ifPresent(e -> {
                throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "INVENTORY_ITEM_PROHIBITED",
                        item.name() + " " + e.reason() + ", so it can't be ordered.").setProperty("field", field);
            });
        }
    }

    private CustomerRef activeCustomer(UUID tenantId, UUID customerId) {
        CustomerRef s = customers.find(tenantId, customerId).orElseThrow(() -> new MarunthagamException(
                ErrorKind.NOT_FOUND, "PARTY_CUSTOMER_NOT_FOUND", "This customer doesn't exist."));
        if (!s.active()) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "SALES_ORDER_CUSTOMER_INACTIVE",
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
                    () -> new MarunthagamException(ErrorKind.INVALID, "SALES_ORDER_BRANCH_INVALID",
                            "Choose one of the branches you work at.").setProperty("field", "branchId"));
        }
        if (usable.size() == 1) {
            return usable.get(0).id();
        }
        if (usable.isEmpty()) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "SALES_ORDER_NO_BRANCH",
                    "You are not assigned to a branch yet. Ask the owner to add you to one.");
        }
        throw new MarunthagamException(ErrorKind.INVALID, "SALES_ORDER_BRANCH_REQUIRED",
                "Choose the branch this order is for.").setProperty("field", "branchId");
    }

    private SalesOrder find(UUID tenantId, UUID id) {
        return orders.findByTenantIdAndId(tenantId, id).orElseThrow(SalesOrderService::notFound);
    }

    private SalesOrder held(UUID tenantId, UUID id) {
        return orders.findForUpdate(tenantId, id).orElseThrow(SalesOrderService::notFound);
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "SALES_ORDER_NOT_FOUND", "This sales order doesn't exist.");
    }

    private static void checkVersion(SalesOrder order, long version) {
        if (order.getVersion() != version) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
    }

    private static SalesOrderStatus status(String text) {
        try {
            return SalesOrderStatus.valueOf(text.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_ORDER_STATUS_INVALID",
                    "Status must be one of " + Arrays.stream(SalesOrderStatus.values()).map(Enum::name)
                            .collect(Collectors.joining(", ")) + ".").setProperty("field", "status");
        }
    }

    private static String money(BigDecimal v) {
        return SalesText.rate(v);
    }

    private static String pct(BigDecimal v) {
        return SalesText.amount(v);
    }

    private static Map<String, Object> snapshot(SalesOrderDetailResponse o) {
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
        for (SalesOrderLineResponse l : o.lines()) {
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
