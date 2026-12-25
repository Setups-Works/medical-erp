package com.setupsworks.marunthagam.modules.purchase.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.approval.api.ApprovalGate;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade;
import com.setupsworks.marunthagam.modules.catalog.api.CatalogFacade.ItemRef;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.inventory.api.ProhibitedStock;
import com.setupsworks.marunthagam.modules.party.api.SupplierLookup;
import com.setupsworks.marunthagam.modules.party.api.SupplierLookup.SupplierRef;
import com.setupsworks.marunthagam.modules.purchase.api.PurchaseOrderCancelling;
import com.setupsworks.marunthagam.modules.purchase.api.PurchaseOrderEditing;
import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseOrderRules;
import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseOrderStatus;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseOrderStore;
import com.setupsworks.marunthagam.modules.purchase.repository.PurchaseOrderStore.Header;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.modules.tenancy.api.FinancialYearLookup;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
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

    public static final String VIEW = "purchase.order.view";
    public static final String MANAGE = "purchase.order.manage";
    /** The number series document type (a platform list row added by V202612031600). */
    static final String DOC_TYPE = "PO";
    static final int MIN_SEARCH = 2;
    static final String APPROVAL_REQUIRED = "PURCHASE_ORDER_APPROVAL_REQUIRED";

    private final PurchaseOrderStore store;
    private final SupplierLookup suppliers;
    private final CatalogFacade catalog;
    private final BranchDirectory branches;
    private final BranchAccess branchAccess;
    private final FinancialYearLookup years;
    private final NumberSeriesFacade numbers;
    private final ApprovalGate approvals;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final PurchaseOrderProperties properties;
    private final Clock clock;
    private final ApplicationEventPublisher events;
    private final ProhibitedStock prohibited;

    PurchaseOrderService(PurchaseOrderStore store, SupplierLookup suppliers, CatalogFacade catalog,
            BranchDirectory branches, BranchAccess branchAccess, FinancialYearLookup years, NumberSeriesFacade numbers,
            PermissionChecker permissions, AuditRecorder audit, PurchaseOrderProperties properties, Clock clock, ApprovalGate approvals,
            ApplicationEventPublisher events, ProhibitedStock prohibited) {
        this.events = events;
        this.prohibited = prohibited;
        this.approvals = approvals;
        this.store = store;
        this.suppliers = suppliers;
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

    public record OrderSummary(UUID id, UUID branchId, String branchName, String docNo, LocalDate docDate,
            UUID supplierId, String supplierName, LocalDate expectedDate, String status, int lineCount,
            String subtotal, long version) {
    }

    /** API_GUIDELINES.md page envelope. */
    public record OrderPage(List<OrderSummary> items, int page, int size, long totalItems, int totalPages) {
    }

    public record OrderSupplier(UUID id, String code, String name) {
    }

    public record OrderLine(int lineNo, UUID itemId, String itemCode, String itemName, String qty, String rate,
            String amount, String receivedQty) {
    }

    public record OrderDetail(UUID id, UUID branchId, String branchName, UUID fyId, String docNo, LocalDate docDate,
            OrderSupplier supplier, LocalDate expectedDate, String notes, String status, String subtotal,
            Instant issuedAt, Instant cancelledAt, String cancelReason, Instant createdAt, long version,
            List<OrderLine> lines) {
    }

    /** {@code replayed}: an earlier create with the same Idempotency-Key was returned. */
    public record Created(OrderDetail order, boolean replayed) {
    }

    public record BranchOption(UUID id, String name, String code, boolean headOffice) {
    }

    /** What the new-order screen needs: the branches the person may order for, the limits, the statuses. */
    public record OrderOptions(List<BranchOption> branches, int maxLines, int notesMaxLength, int reasonMaxLength,
            List<String> statuses) {
    }

    public record NewLine(UUID itemId, String qty, String rate) {
    }

    public record NewOrder(UUID supplierId, UUID branchId, LocalDate expectedDate, String notes, List<NewLine> lines) {
    }

    public record ChangedOrder(UUID supplierId, LocalDate expectedDate, String notes, List<NewLine> lines) {
    }

    public record Filters(String status, UUID supplierId, UUID branchId, String q, LocalDate from, LocalDate to) {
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
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PURCHASE_SEARCH_TOO_SHORT",
                    "Type at least " + MIN_SEARCH + " letters to search.");
        }
        if (f.from() != null && f.to() != null && f.from().isAfter(f.to())) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PURCHASE_ORDER_DATE_RANGE_INVALID",
                    "The 'from' date can't be after the 'to' date.");
        }
        String status = f.status() == null || f.status().isBlank() ? null : status(f.status()).name();
        PurchaseOrderStore.Filter filter = new PurchaseOrderStore.Filter(status, f.supplierId(), f.branchId(),
                search == null ? null : PurchaseOrderStore.likePattern(search), f.from(), f.to());
        long total = store.count(tenantId, filter);
        long offset = (long) page * size; // long maths: page * size from the query string must not wrap
        List<OrderSummary> rows = offset >= total ? List.of()
                : store.page(tenantId, filter, (int) offset, size).stream().map(PurchaseOrderService::summary).toList();
        return new OrderPage(rows, page, size, total, (int) ((total + size - 1) / size));
    }

    @Transactional(readOnly = true)
    public OrderDetail get(UUID id) {
        permissions.require(VIEW);
        return detail(TenantContext.requireTenantId(), find(TenantContext.requireTenantId(), id, false));
    }

    /** The order an earlier create with this Idempotency-Key made. */
    @Transactional(readOnly = true)
    public Optional<OrderDetail> placed(UUID idempotencyKey) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        return store.findByIdempotencyKey(tenantId, idempotencyKey).map(o -> detail(tenantId, o));
    }

    @Transactional(readOnly = true)
    public OrderOptions options() {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        List<BranchSummary> usable = usableBranches(tenantId);
        return new OrderOptions(
                usable.stream().map(b -> new BranchOption(b.id(), b.name(), b.code(), b.headOffice())).toList(),
                properties.maxLines(), PurchaseOrderRules.NOTES_MAX, PurchaseOrderRules.REASON_MAX,
                Arrays.stream(PurchaseOrderStatus.values()).map(Enum::name).toList());
    }

    // ------------------------------------------------------------------ writes

    @Transactional
    public Created create(NewOrder cmd, UUID idempotencyKey) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        if (idempotencyKey != null) {
            Header earlier = store.findByIdempotencyKey(tenantId, idempotencyKey).orElse(null);
            if (earlier != null) {
                return replay(tenantId, earlier, cmd);
            }
        }
        List<PurchaseOrderStore.NewLine> lines = checkLines(cmd.lines());
        SupplierRef supplier = activeSupplier(tenantId, cmd.supplierId());
        checkItems(cmd.lines());
        UUID branchId = branch(tenantId, cmd.branchId());
        LocalDate docDate = LocalDate.now(clock);
        PurchaseOrderRules.checkExpectedDate(cmd.expectedDate(), docDate);
        UUID fyId = years.forBranchOn(branchId, docDate).orElseThrow(() -> new MarunthagamException(
                HttpStatus.UNPROCESSABLE_ENTITY, "PURCHASE_ORDER_NO_FINANCIAL_YEAR",
                "There is no financial year for today's date. Ask the owner to set up the books.")).id();
        // A missing / inactive / used-up series is a 409 TENANCY_NUMBER_SERIES_* Problem with its own friendly text.
        String docNo = numbers.next(branchId, DOC_TYPE, fyId, null).number();
        BigDecimal subtotal = PurchaseOrderRules.subtotal(lines.stream().map(PurchaseOrderStore.NewLine::amount).toList());
        String notes = PurchaseOrderRules.clean(cmd.notes());
        UUID id;
        try {
            id = store.insert(new PurchaseOrderStore.NewOrder(tenantId, branchId, fyId, docNo, docDate, supplier.id(),
                    cmd.expectedDate(), notes, subtotal, idempotencyKey, userId, clock.instant()), lines);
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
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.PURCHASE_ORDER, id,
                "Purchase order " + docNo + " to " + supplier.name()).after(snapshot(order)));
        return new Created(order, false);
    }

    /** Replaces the content of a DRAFT. {@code ifMatch} is the version the screen last read. */
    @Transactional
    public OrderDetail update(UUID id, ChangedOrder cmd, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Header order = find(tenantId, id, true);
        checkVersion(order, ifMatch);
        if (!status(order.status()).canEdit()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PURCHASE_ORDER_NOT_DRAFT",
                    "Only a draft order can be changed. This one is " + order.status().toLowerCase() + ".");
        }
        branch(tenantId, order.branchId());
        List<PurchaseOrderStore.NewLine> lines = checkLines(cmd.lines());
        SupplierRef supplier = activeSupplier(tenantId, cmd.supplierId());
        checkItems(cmd.lines());
        PurchaseOrderRules.checkExpectedDate(cmd.expectedDate(), order.docDate());
        // A listener may refuse (an order placed with a distributor online has its own copy of the lines, MKT-03).
        events.publishEvent(new PurchaseOrderEditing(tenantId, id));
        OrderDetail before = detail(tenantId, order);
        BigDecimal subtotal = PurchaseOrderRules.subtotal(lines.stream().map(PurchaseOrderStore.NewLine::amount).toList());
        UUID userId = TenantContext.userId().orElse(null);
        store.update(tenantId, id, supplier.id(), cmd.expectedDate(), PurchaseOrderRules.clean(cmd.notes()), subtotal,
                lines, userId, clock.instant());
        OrderDetail after = detail(tenantId, find(tenantId, id, false));
        // What an approver was asked about is the supplier and the lines: change either and they must be asked again.
        if (!before.supplier().id().equals(after.supplier().id()) || !before.lines().equals(after.lines())) {
            approvals.withdraw("PURCHASE", id, userId);
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.PURCHASE_ORDER, id,
                "Changed purchase order " + order.docNo()).before(snapshot(before)).after(snapshot(after)));
        return after;
    }

    /** DRAFT to ISSUED. {@code ifMatch} is the version the screen last read. */
    @Transactional
    public OrderDetail issue(UUID id, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Header order = find(tenantId, id, true);
        checkVersion(order, ifMatch);
        if (!status(order.status()).canIssue()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PURCHASE_ORDER_NOT_DRAFT",
                    "Only a draft order can be issued. This one is " + order.status().toLowerCase() + ".");
        }
        if (order.lineCount() < 1) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "PURCHASE_ORDER_NO_LINES",
                    "Add at least one medicine before issuing the order.");
        }
        activeSupplier(tenantId, order.supplierId());
        // The list may have grown since the draft was made.
        List<UUID> ordered = store.lines(tenantId, id).stream().map(PurchaseOrderStore.Line::itemId).distinct().toList();
        prohibited.active(tenantId, ordered).stream().filter(e -> e.batchNo() == null).findFirst().ifPresent(e -> {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "INVENTORY_ITEM_PROHIBITED",
                    e.itemName() + " " + e.reason() + ", so it can't be ordered. Take it off the order.");
        });
        UUID userId = TenantContext.userId().orElse(null);
        // A big order needs a second person's approval first (PLT-19); the request is kept even though this call is refused.
        ApprovalGate.Result gate = approvals.check("PURCHASE", id, order.docNo(), order.branchId(), order.subtotal(),
                "Purchase order " + order.docNo() + " to " + order.supplierName() + ", ₹" + order.subtotal().setScale(2, java.math.RoundingMode.HALF_UP).toPlainString(), userId);
        if (gate.outcome() == ApprovalGate.Outcome.PENDING) {
            throw new MarunthagamException(HttpStatus.CONFLICT, APPROVAL_REQUIRED,
                    "This order is above the approval limit. It was sent for approval and can be issued once it is approved.");
        }
        store.markIssued(tenantId, id, userId, clock.instant());
        OrderDetail after = detail(tenantId, find(tenantId, id, false));
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.PURCHASE_ORDER, id,
                "Issued purchase order " + order.docNo()).before(statusSnapshot(order.status(), null, null))
                .after(statusSnapshot(after.status(), after.issuedAt(), null)));
        return after;
    }

    /** DRAFT or ISSUED to CANCELLED, with a reason; the order stays on record. */
    @Transactional
    public OrderDetail cancel(UUID id, String reasonText, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Header order = find(tenantId, id, true);
        checkVersion(order, ifMatch);
        if (!status(order.status()).canCancel()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PURCHASE_ORDER_NOT_CANCELLABLE",
                    "This order is already cancelled.");
        }
        String reason = PurchaseOrderRules.clean(reasonText);
        if (reason == null || reason.length() > PurchaseOrderRules.REASON_MAX) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PURCHASE_ORDER_REASON_INVALID",
                    "Say why you are cancelling, in up to " + PurchaseOrderRules.REASON_MAX + " characters.")
                    .setProperty("field", "reason");
        }
        UUID userId = TenantContext.userId().orElse(null);
        // A listener may refuse (an order already sent to a distributor online is withdrawn there first, MKT-03).
        events.publishEvent(new PurchaseOrderCancelling(tenantId, id));
        store.markCancelled(tenantId, id, reason, userId, clock.instant());
        OrderDetail after = detail(tenantId, find(tenantId, id, false));
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.PURCHASE_ORDER, id,
                "Cancelled purchase order " + order.docNo()).before(statusSnapshot(order.status(), null, null))
                .after(statusSnapshot(after.status(), null, reason)));
        return after;
    }

    // ------------------------------------------------------------------ helpers

    private Created replay(UUID tenantId, Header earlier, NewOrder cmd) {
        if (!earlier.supplierId().equals(cmd.supplierId())) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "COMMON_IDEMPOTENCY_MISMATCH",
                    "This request was already used for a different purchase order.");
        }
        return new Created(detail(tenantId, earlier), true);
    }

    /** Count, quantity, rate and duplicate checks (no database needed); returns the lines with amounts worked out. */
    private List<PurchaseOrderStore.NewLine> checkLines(List<NewLine> lines) {
        if (lines == null || lines.isEmpty()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PURCHASE_ORDER_LINES_REQUIRED",
                    "Add at least one medicine to the order.").setProperty("field", "lines");
        }
        if (lines.size() > properties.maxLines()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PURCHASE_ORDER_TOO_MANY_LINES",
                    "An order can have at most " + properties.maxLines() + " medicines. Split it into two orders.")
                    .setProperty("field", "lines");
        }
        Set<UUID> seen = new java.util.HashSet<>();
        List<PurchaseOrderStore.NewLine> out = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            NewLine l = lines.get(i);
            BigDecimal qty = PurchaseOrderRules.qty(l.qty(), "lines[" + i + "].qty");
            BigDecimal rate = PurchaseOrderRules.rate(l.rate(), "lines[" + i + "].rate");
            if (l.itemId() == null || !seen.add(l.itemId())) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "PURCHASE_ORDER_DUPLICATE_ITEM",
                        "This medicine is already on the order. Change its quantity instead.")
                        .setProperty("field", "lines[" + i + "].itemId");
            }
            out.add(new PurchaseOrderStore.NewLine(l.itemId(), qty, rate, PurchaseOrderRules.amount(qty, rate)));
        }
        return out;
    }

    private void checkItems(List<NewLine> lines) {
        List<ProhibitedStock.Entry> listed = prohibited.active(TenantContext.requireTenantId(),
                lines.stream().map(NewLine::itemId).distinct().toList());
        for (int i = 0; i < lines.size(); i++) {
            String field = "lines[" + i + "].itemId";
            ItemRef item = catalog.findItem(lines.get(i).itemId()).orElseThrow(() -> new MarunthagamException(
                    HttpStatus.NOT_FOUND, "PURCHASE_ORDER_ITEM_NOT_FOUND", "This medicine doesn't exist.")
                    .setProperty("field", field));
            if (!item.active()) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "PURCHASE_ORDER_ITEM_INACTIVE",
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

    private SupplierRef activeSupplier(UUID tenantId, UUID supplierId) {
        SupplierRef s = suppliers.find(tenantId, supplierId).orElseThrow(() -> new MarunthagamException(
                HttpStatus.NOT_FOUND, "PARTY_SUPPLIER_NOT_FOUND", "This supplier doesn't exist."));
        if (!s.active()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "PURCHASE_ORDER_SUPPLIER_INACTIVE",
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
                    () -> new MarunthagamException(HttpStatus.BAD_REQUEST, "PURCHASE_ORDER_BRANCH_INVALID",
                            "Choose one of the branches you work at.").setProperty("field", "branchId"));
        }
        if (usable.size() == 1) {
            return usable.get(0).id();
        }
        if (usable.isEmpty()) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "PURCHASE_ORDER_NO_BRANCH",
                    "You are not assigned to a branch yet. Ask the owner to add you to one.");
        }
        throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PURCHASE_ORDER_BRANCH_REQUIRED",
                "Choose the branch this order is for.").setProperty("field", "branchId");
    }

    private Header find(UUID tenantId, UUID id, boolean forUpdate) {
        return store.find(tenantId, id, forUpdate).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "PURCHASE_ORDER_NOT_FOUND", "This purchase order doesn't exist."));
    }

    private static void checkVersion(Header order, String ifMatch) {
        if (Versions.fromIfMatch(ifMatch) != order.version()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
    }

    private static PurchaseOrderStatus status(String text) {
        try {
            return PurchaseOrderStatus.valueOf(text.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PURCHASE_ORDER_STATUS_INVALID",
                    "Status must be one of " + Arrays.stream(PurchaseOrderStatus.values()).map(Enum::name)
                            .collect(Collectors.joining(", ")) + ".").setProperty("field", "status");
        }
    }

    private OrderDetail detail(UUID tenantId, Header h) {
        List<OrderLine> lines = store.lines(tenantId, h.id()).stream()
                .map(l -> new OrderLine(l.lineNo(), l.itemId(), l.itemCode(), l.itemName(), qty(l.qty()),
                        money(l.rate()), money(l.amount()), qty(l.receivedQty())))
                .toList();
        return new OrderDetail(h.id(), h.branchId(), h.branchName(), h.fyId(), h.docNo(), h.docDate(),
                new OrderSupplier(h.supplierId(), h.supplierCode(), h.supplierName()), h.expectedDate(), h.notes(),
                h.status(), money(h.subtotal()), h.issuedAt(), h.cancelledAt(), h.cancelReason(), h.createdAt(),
                h.version(), lines);
    }

    private static OrderSummary summary(Header h) {
        return new OrderSummary(h.id(), h.branchId(), h.branchName(), h.docNo(), h.docDate(), h.supplierId(),
                h.supplierName(), h.expectedDate(), h.status(), h.lineCount(), money(h.subtotal()), h.version());
    }

    private static String money(BigDecimal v) {
        return v.setScale(PurchaseOrderRules.MONEY_SCALE, java.math.RoundingMode.HALF_UP).toPlainString();
    }

    private static String qty(BigDecimal v) {
        return v.setScale(PurchaseOrderRules.QTY_SCALE, java.math.RoundingMode.HALF_UP).toPlainString();
    }

    private static Map<String, Object> snapshot(OrderDetail o) {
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
        for (OrderLine l : o.lines()) {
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
