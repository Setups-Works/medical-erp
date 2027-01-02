package com.setupsworks.marunthagam.modules.purchase.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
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
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.approval.api.ApprovalGate;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade.ItemRef;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.inventory.api.ProhibitedStock;
import com.setupsworks.marunthagam.modules.party.api.SupplierLookup.SupplierRef;
import com.setupsworks.marunthagam.modules.party.api.SupplierLookup;
import com.setupsworks.marunthagam.modules.purchase.api.PurchaseOrderCancelling;
import com.setupsworks.marunthagam.modules.purchase.api.PurchaseOrderEditing;
import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseOrder;
import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseOrderLine.Content;
import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseOrderLine;
import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseOrderRules;
import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseOrderStatus;
import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseSupplier;
import com.setupsworks.marunthagam.modules.purchase.dto.request.PurchaseOrderCancelRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.request.PurchaseOrderCreateRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.request.PurchaseOrderFilter;
import com.setupsworks.marunthagam.modules.purchase.dto.request.PurchaseOrderLineRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.request.PurchaseOrderUpdateRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.response.OrderDetailResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.OrderLineResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.OrderOptionsResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.OrderPageResponse;
import com.setupsworks.marunthagam.modules.purchase.mapper.PurchaseOrderMapper;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseBranchRepository;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseOrderLineRepository.LineCount;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseOrderLineRepository.LineRow;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseOrderLineRepository;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseOrderRepository;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseOrderSpecifications;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseSupplierRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.FinancialYearLookup;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Purchase orders (PUR-01): what the pharmacy asks a supplier for. Reading needs {@code purchase.order.view}; creating,
 * changing, issuing and cancelling need {@code purchase.order.manage}. Tenant from the token only.
 *
 * <p>Rules this task set itself (⚠ Prakalya to confirm; the list is also in the module AGENTS.md):
 * <ul>
 * <li>An order is DRAFT when created, can be ISSUED (needs at least one line and an active supplier) and can be
 * CANCELLED from DRAFT or ISSUED with a reason; a cancelled order is final. An order is never deleted.</li>
 * <li>Only a DRAFT can be changed: supplier, expected date, notes and lines (the lines are replaced). Number, order date
 * and branch stay, and the person must work at that branch. A change of supplier or lines withdraws any approval asked or
 * given for it. An order placed online with a distributor (MKT-03) is withdrawn there instead.</li>
 * <li>The order date is today (injected Clock) and cannot be chosen; the expected date, when given, is not before it.</li>
 * <li>The supplier must be an active supplier of this tenant; a medicine must be active and not discontinued; a
 * medicine appears once per order; at most {@code meno.purchase.order.max-lines} lines (200).</li>
 * <li>It is not a tax document: rate is the expected PTR before GST, amount = qty x rate (4 decimals, half up), the
 * subtotal is their sum. The server stores the rate sent; the screen defaults it from the supplier's agreed rate.</li>
 * <li>The order belongs to a branch. The request may name one the person works at (user_branch; the owner works at
 * all); left out, it is the person's only branch. The number is the "PO" series of that branch and financial year
 * (/admin/number-series), taken in the same transaction as the order, so a failed create gives it back.</li>
 * <li>Idempotency-Key: the same key again returns the order the first call made (200), as long as it is for the same
 * supplier; another supplier with a used key is COMMON_IDEMPOTENCY_MISMATCH (422).</li>
 * <li>Listing shows the orders of every branch of the tenant (with the branch), not only the person's own.</li>
 * </ul>
 */
@Service
public class PurchaseOrderService {

    /** The number series document type (a platform list row added by V202612031600). */
    static final String DOC_TYPE = "PO";
    private static final int MIN_SEARCH = 2;
    /** Ties by creation then id (UUIDv7, time-ordered) so pages never overlap. */
    private static final Sort NEWEST = Sort.by(Sort.Order.desc("docDate"), Sort.Order.desc("createdAt"),
            Sort.Order.desc("id"));
    static final String APPROVAL_REQUIRED = "PURCHASE_ORDER_APPROVAL_REQUIRED";

    private final PurchaseOrderRepository orders;
    private final PurchaseOrderLineRepository lineStore;
    private final PurchaseBranchRepository branchRows;
    private final PurchaseSupplierRepository supplierRows;
    private final PurchaseOrderMapper mapper;
    private final SupplierLookup suppliers;
    private final CatalogFacade catalog;
    private final BranchDirectory branches;
    private final BranchAccess branchAccess;
    private final FinancialYearLookup years;
    private final NumberSeriesFacade numbers;
    private final ApprovalGate approvals;
    private final AuditRecorder audit;
    private final PurchaseOrderProperties properties;
    private final Clock clock;
    private final ApplicationEventPublisher events;
    private final ProhibitedStock prohibited;

    PurchaseOrderService(PurchaseOrderRepository orders, PurchaseOrderLineRepository lineStore,
            PurchaseBranchRepository branchRows, PurchaseSupplierRepository supplierRows, PurchaseOrderMapper mapper,
            SupplierLookup suppliers, CatalogFacade catalog,
            BranchDirectory branches, BranchAccess branchAccess, FinancialYearLookup years, NumberSeriesFacade numbers,
            AuditRecorder audit, PurchaseOrderProperties properties, Clock clock, ApprovalGate approvals,
            ApplicationEventPublisher events, ProhibitedStock prohibited) {
        this.events = events;
        this.prohibited = prohibited;
        this.approvals = approvals;
        this.orders = orders;
        this.lineStore = lineStore;
        this.branchRows = branchRows;
        this.supplierRows = supplierRows;
        this.mapper = mapper;
        this.suppliers = suppliers;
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
    public record Created(OrderDetailResponse order, boolean replayed) {
    }

    // ------------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public OrderPageResponse list(PurchaseOrderFilter f, int page, int size) {
        UUID tenantId = TenantContext.requireTenantId();
        String search = f.q() == null ? null : f.q().trim().replaceAll("\\s+", " ");
        if (search != null && search.isEmpty()) {
            search = null;
        }
        if (search != null && search.length() < MIN_SEARCH) {
            throw new MarunthagamException(ErrorKind.INVALID, "PURCHASE_SEARCH_TOO_SHORT",
                    "Type at least " + MIN_SEARCH + " letters to search.");
        }
        if (f.from() != null && f.to() != null && f.from().isAfter(f.to())) {
            throw new MarunthagamException(ErrorKind.INVALID, "PURCHASE_ORDER_DATE_RANGE_INVALID",
                    "The 'from' date can't be after the 'to' date.");
        }
        PurchaseOrderStatus status = f.status() == null || f.status().isBlank() ? null : status(f.status());
        Page<PurchaseOrder> found = orders.findAll(PurchaseOrderSpecifications.matching(tenantId, status,
                f.supplierId(), f.branchId(), search == null ? null : SearchText.contains(search), f.from(), f.to()),
                Paging.at(page, size).withSort(NEWEST));
        Map<UUID, Long> counts = lineStore.lineCounts(tenantId, found.map(PurchaseOrder::getId).getContent()).stream()
                .collect(Collectors.toMap(LineCount::getOrderId, LineCount::getLineCount));
        return new OrderPageResponse(found.map(o -> mapper.toSummary(o, counts.getOrDefault(o.getId(), 0L).intValue()))
                .getContent(), page, size, found.getTotalElements(), found.getTotalPages());
    }

    @Transactional(readOnly = true)
    public OrderDetailResponse get(UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        return detail(tenantId, orders.findByTenantIdAndId(tenantId, id).orElseThrow(PurchaseOrderService::notFound));
    }

    /** The order an earlier create with this Idempotency-Key made. */
    @Transactional(readOnly = true)
    public Optional<OrderDetailResponse> placed(UUID idempotencyKey) {
        UUID tenantId = TenantContext.requireTenantId();
        return orders.findByTenantIdAndIdempotencyKey(tenantId, idempotencyKey).map(o -> detail(tenantId, o));
    }

    @Transactional(readOnly = true)
    public OrderOptionsResponse options() {
        UUID tenantId = TenantContext.requireTenantId();
        List<BranchSummary> usable = usableBranches(tenantId);
        return new OrderOptionsResponse(
                usable.stream().map(mapper::toBranch).toList(),
                properties.maxLines(), PurchaseOrderRules.NOTES_MAX, PurchaseOrderRules.REASON_MAX,
                Arrays.stream(PurchaseOrderStatus.values()).map(Enum::name).toList());
    }

    // ------------------------------------------------------------------ writes

    @Transactional
    public Created create(PurchaseOrderCreateRequest cmd, UUID idempotencyKey) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        if (idempotencyKey != null) {
            orders.lock("purchase_order:" + tenantId + ":" + idempotencyKey);
            PurchaseOrder earlier = orders.findByTenantIdAndIdempotencyKey(tenantId, idempotencyKey).orElse(null);
            if (earlier != null) {
                return replay(tenantId, earlier, cmd);
            }
        }
        List<Content> lines = checkLines(cmd.lines());
        SupplierRef supplier = activeSupplier(tenantId, cmd.supplierId());
        checkItems(cmd.lines());
        UUID branchId = branch(tenantId, cmd.branchId());
        LocalDate docDate = LocalDate.now(clock);
        PurchaseOrderRules.checkExpectedDate(cmd.expectedDate(), docDate);
        UUID fyId = years.forBranchOn(branchId, docDate).orElseThrow(() -> new MarunthagamException(
                ErrorKind.RULE_VIOLATION, "PURCHASE_ORDER_NO_FINANCIAL_YEAR",
                "There is no financial year for today's date. Ask the owner to set up the books.")).id();
        // A missing / inactive / used-up series is a 409 TENANCY_NUMBER_SERIES_* Problem with its own friendly text.
        String docNo = numbers.next(branchId, DOC_TYPE, fyId, null).number();
        BigDecimal subtotal = PurchaseOrderRules.subtotal(lines.stream().map(Content::amount).toList());
        String notes = PurchaseOrderRules.clean(cmd.notes());
        PurchaseOrder saved = orders.saveAndFlush(new PurchaseOrder(tenantId,
                branchRows.findByTenantIdAndId(tenantId, branchId).orElseThrow(),
                new PurchaseOrder.Numbers(fyId, docNo, docDate),
                new PurchaseOrder.Content(supplierRow(tenantId, supplier.id()), cmd.expectedDate(), notes, subtotal),
                idempotencyKey, userId, clock.instant()));
        UUID id = saved.getId();
        saveLines(tenantId, id, lines, userId);
        OrderDetailResponse order = detail(tenantId, saved);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.PURCHASE_ORDER, id,
                "Purchase order " + docNo + " to " + supplier.name()).after(snapshot(order)));
        return new Created(order, false);
    }

    /** Replaces the content of a DRAFT. {@code version} is the version the screen last read. */
    @Transactional
    public OrderDetailResponse update(UUID id, PurchaseOrderUpdateRequest cmd, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        PurchaseOrder order = forUpdate(tenantId, id);
        checkVersion(order, version);
        if (!order.getStatus().canEdit()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "PURCHASE_ORDER_NOT_DRAFT",
                    "Only a draft order can be changed. This one is " + order.getStatus().name().toLowerCase(Locale.ROOT) + ".");
        }
        branch(tenantId, order.getBranch().getId());
        List<Content> lines = checkLines(cmd.lines());
        SupplierRef supplier = activeSupplier(tenantId, cmd.supplierId());
        checkItems(cmd.lines());
        PurchaseOrderRules.checkExpectedDate(cmd.expectedDate(), order.getDocDate());
        // A listener may refuse (an order placed with a distributor online has its own copy of the lines, MKT-03).
        events.publishEvent(new PurchaseOrderEditing(tenantId, id));
        OrderDetailResponse before = detail(tenantId, order);
        BigDecimal subtotal = PurchaseOrderRules.subtotal(lines.stream().map(Content::amount).toList());
        UUID userId = TenantContext.userId().orElse(null);
        order.change(new PurchaseOrder.Content(supplierRow(tenantId, supplier.id()), cmd.expectedDate(),
                PurchaseOrderRules.clean(cmd.notes()), subtotal), userId, clock.instant());
        lineStore.deleteLines(tenantId, id);
        saveLines(tenantId, id, lines, userId);
        OrderDetailResponse after = detail(tenantId, order);
        // What an approver was asked about is the supplier and the lines: change either and they must be asked again.
        if (!before.supplier().id().equals(after.supplier().id()) || !before.lines().equals(after.lines())) {
            approvals.withdraw("PURCHASE", id, userId);
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.PURCHASE_ORDER, id,
                "Changed purchase order " + order.getDocNo()).before(snapshot(before)).after(snapshot(after)));
        return after;
    }

    /** DRAFT to ISSUED. {@code version} is the version the screen last read. */
    @Transactional
    public OrderDetailResponse issue(UUID id, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        PurchaseOrder order = forUpdate(tenantId, id);
        checkVersion(order, version);
        if (!order.getStatus().canIssue()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "PURCHASE_ORDER_NOT_DRAFT",
                    "Only a draft order can be issued. This one is " + order.getStatus().name().toLowerCase(Locale.ROOT) + ".");
        }
        List<UUID> ordered = lineStore.findLines(tenantId, id).stream().map(LineRow::getItemId).distinct().toList();
        if (ordered.isEmpty()) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "PURCHASE_ORDER_NO_LINES",
                    "Add at least one medicine before issuing the order.");
        }
        activeSupplier(tenantId, order.getSupplier().getId());
        // The list may have grown since the draft was made.
        prohibited.active(tenantId, ordered).stream().filter(e -> e.batchNo() == null).findFirst().ifPresent(e -> {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "INVENTORY_ITEM_PROHIBITED",
                    e.itemName() + " " + e.reason() + ", so it can't be ordered. Take it off the order.");
        });
        UUID userId = TenantContext.userId().orElse(null);
        // A big order needs a second person's approval first (PLT-19); the request is kept even though this call is refused.
        ApprovalGate.Result gate = approvals.check("PURCHASE", id, order.getDocNo(), order.getBranch().getId(), order.getSubtotal(),
                "Purchase order " + order.getDocNo() + " to " + order.getSupplier().getName() + ", ₹" + order.getSubtotal().setScale(2, RoundingMode.HALF_UP).toPlainString(), userId);
        if (gate.outcome() == ApprovalGate.Outcome.PENDING) {
            throw new MarunthagamException(ErrorKind.CONFLICT, APPROVAL_REQUIRED,
                    "This order is above the approval limit. It was sent for approval and can be issued once it is approved.");
        }
        String before = order.getStatus().name();
        order.issue(userId, clock.instant());
        orders.flush();
        OrderDetailResponse after = detail(tenantId, order);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.PURCHASE_ORDER, id,
                "Issued purchase order " + order.getDocNo()).before(statusSnapshot(before, null, null))
                .after(statusSnapshot(after.status(), after.issuedAt(), null)));
        return after;
    }

    /** DRAFT or ISSUED to CANCELLED, with a reason; the order stays on record. */
    @Transactional
    public OrderDetailResponse cancel(UUID id, PurchaseOrderCancelRequest request, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        PurchaseOrder order = forUpdate(tenantId, id);
        checkVersion(order, version);
        if (!order.getStatus().canCancel()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "PURCHASE_ORDER_NOT_CANCELLABLE",
                    "This order is already cancelled.");
        }
        String reason = PurchaseOrderRules.clean(request.reason());
        if (reason == null || reason.length() > PurchaseOrderRules.REASON_MAX) {
            throw new MarunthagamException(ErrorKind.INVALID, "PURCHASE_ORDER_REASON_INVALID",
                    "Say why you are cancelling, in up to " + PurchaseOrderRules.REASON_MAX + " characters.")
                    .setProperty("field", "reason");
        }
        UUID userId = TenantContext.userId().orElse(null);
        // A listener may refuse (an order already sent to a distributor online is withdrawn there first, MKT-03).
        events.publishEvent(new PurchaseOrderCancelling(tenantId, id));
        String before = order.getStatus().name();
        order.cancel(reason, userId, clock.instant());
        orders.flush();
        OrderDetailResponse after = detail(tenantId, order);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.PURCHASE_ORDER, id,
                "Cancelled purchase order " + order.getDocNo()).before(statusSnapshot(before, null, null))
                .after(statusSnapshot(after.status(), null, reason)));
        return after;
    }

    // ------------------------------------------------------------------ helpers

    private Created replay(UUID tenantId, PurchaseOrder earlier, PurchaseOrderCreateRequest cmd) {
        if (!earlier.getSupplier().getId().equals(cmd.supplierId())) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "COMMON_IDEMPOTENCY_MISMATCH",
                    "This request was already used for a different purchase order.");
        }
        return new Created(detail(tenantId, earlier), true);
    }

    /** Count, quantity, rate and duplicate checks (no database needed); returns the lines with amounts worked out. */
    private List<Content> checkLines(List<PurchaseOrderLineRequest> lines) {
        if (lines == null || lines.isEmpty()) {
            throw new MarunthagamException(ErrorKind.INVALID, "PURCHASE_ORDER_LINES_REQUIRED",
                    "Add at least one medicine to the order.").setProperty("field", "lines");
        }
        if (lines.size() > properties.maxLines()) {
            throw new MarunthagamException(ErrorKind.INVALID, "PURCHASE_ORDER_TOO_MANY_LINES",
                    "An order can have at most " + properties.maxLines() + " medicines. Split it into two orders.")
                    .setProperty("field", "lines");
        }
        Set<UUID> seen = new HashSet<>();
        List<Content> out = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            PurchaseOrderLineRequest l = lines.get(i);
            BigDecimal qty = PurchaseOrderRules.qty(l.qty(), "lines[" + i + "].qty");
            BigDecimal rate = PurchaseOrderRules.rate(l.rate(), "lines[" + i + "].rate");
            if (l.itemId() == null || !seen.add(l.itemId())) {
                throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "PURCHASE_ORDER_DUPLICATE_ITEM",
                        "This medicine is already on the order. Change its quantity instead.")
                        .setProperty("field", "lines[" + i + "].itemId");
            }
            out.add(new Content(l.itemId(), qty, rate, PurchaseOrderRules.amount(qty, rate)));
        }
        return out;
    }

    private void checkItems(List<PurchaseOrderLineRequest> lines) {
        List<ProhibitedStock.Entry> listed = prohibited.active(TenantContext.requireTenantId(),
                lines.stream().map(PurchaseOrderLineRequest::itemId).distinct().toList());
        for (int i = 0; i < lines.size(); i++) {
            String field = "lines[" + i + "].itemId";
            ItemRef item = catalog.findItem(lines.get(i).itemId()).orElseThrow(() -> new MarunthagamException(
                    ErrorKind.NOT_FOUND, "PURCHASE_ORDER_ITEM_NOT_FOUND", "This medicine doesn't exist.")
                    .setProperty("field", field));
            if (!item.active()) {
                throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "PURCHASE_ORDER_ITEM_INACTIVE",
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

    private SupplierRef activeSupplier(UUID tenantId, UUID supplierId) {
        SupplierRef s = suppliers.find(tenantId, supplierId).orElseThrow(() -> new MarunthagamException(
                ErrorKind.NOT_FOUND, "PARTY_SUPPLIER_NOT_FOUND", "This supplier doesn't exist."));
        if (!s.active()) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "PURCHASE_ORDER_SUPPLIER_INACTIVE",
                    s.name() + " is not active, so you can't order from them.");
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
                    () -> new MarunthagamException(ErrorKind.INVALID, "PURCHASE_ORDER_BRANCH_INVALID",
                            "Choose one of the branches you work at.").setProperty("field", "branchId"));
        }
        if (usable.size() == 1) {
            return usable.get(0).id();
        }
        if (usable.isEmpty()) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "PURCHASE_ORDER_NO_BRANCH",
                    "You are not assigned to a branch yet. Ask the owner to add you to one.");
        }
        throw new MarunthagamException(ErrorKind.INVALID, "PURCHASE_ORDER_BRANCH_REQUIRED",
                "Choose the branch this order is for.").setProperty("field", "branchId");
    }

    private PurchaseOrder forUpdate(UUID tenantId, UUID id) {
        return orders.findForUpdate(tenantId, id).orElseThrow(PurchaseOrderService::notFound);
    }

    private static MarunthagamException notFound() {
        return PurchaseErrors.notFound("PURCHASE_ORDER_NOT_FOUND", "This purchase order doesn't exist.");
    }

    private PurchaseSupplier supplierRow(UUID tenantId, UUID supplierId) {
        return supplierRows.findByTenantIdAndId(tenantId, supplierId).orElseThrow(PurchaseErrors::supplierNotFound);
    }

    /** Numbered from 1 in the order typed. */
    private void saveLines(UUID tenantId, UUID orderId, List<Content> lines, UUID userId) {
        List<PurchaseOrderLine> rows = new ArrayList<>();
        for (Content l : lines) {
            rows.add(new PurchaseOrderLine(tenantId, orderId, rows.size() + 1, l, userId, clock.instant()));
        }
        lineStore.saveAllAndFlush(rows);
    }

    private static void checkVersion(PurchaseOrder order, long version) {
        if (version != order.getVersion()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
    }

    private static PurchaseOrderStatus status(String text) {
        try {
            return PurchaseOrderStatus.valueOf(text.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new MarunthagamException(ErrorKind.INVALID, "PURCHASE_ORDER_STATUS_INVALID",
                    "Status must be one of " + Arrays.stream(PurchaseOrderStatus.values()).map(Enum::name)
                            .collect(Collectors.joining(", ")) + ".").setProperty("field", "status");
        }
    }

    private OrderDetailResponse detail(UUID tenantId, PurchaseOrder o) {
        return mapper.toDetail(o, lineStore.findLines(tenantId, o.getId()).stream().map(mapper::toLine).toList());
    }

    private static Map<String, Object> snapshot(OrderDetailResponse o) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("docNo", o.docNo());
        m.put("status", o.status());
        m.put("branchId", o.branchId().toString());
        m.put("supplierId", o.supplier().id().toString());
        m.put("docDate", o.docDate().toString());
        m.put("expectedDate", o.expectedDate() == null ? null : o.expectedDate().toString());
        m.put("notes", o.notes());
        m.put("subtotal", o.subtotal());
        List<Map<String, String>> lines = new ArrayList<>();
        for (OrderLineResponse l : o.lines()) {
            Map<String, String> line = new LinkedHashMap<>();
            line.put("itemId", l.itemId().toString());
            line.put("qty", l.qty());
            line.put("rate", l.rate());
            line.put("amount", l.amount());
            lines.add(line);
        }
        m.put("lines", lines);
        return m;
    }

    private static Map<String, Object> statusSnapshot(String status, Instant issuedAt, String reason) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("status", status);
        if (issuedAt != null) {
            m.put("issuedAt", issuedAt.toString());
        }
        if (reason != null) {
            m.put("cancelReason", reason);
        }
        return m;
    }
}
