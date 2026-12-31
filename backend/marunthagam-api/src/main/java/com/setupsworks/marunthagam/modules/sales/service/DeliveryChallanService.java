package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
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
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.party.api.TransporterDirectory;
import com.setupsworks.marunthagam.modules.party.api.TransporterDirectory.TransporterRef;
import com.setupsworks.marunthagam.modules.sales.domain.DeliveryChallanRules;
import com.setupsworks.marunthagam.modules.sales.domain.DeliveryChallanStatus;
import com.setupsworks.marunthagam.modules.sales.domain.SalesOrder;
import com.setupsworks.marunthagam.modules.sales.domain.SalesOrderRules;
import com.setupsworks.marunthagam.modules.sales.domain.SalesOrderStatus;
import com.setupsworks.marunthagam.modules.sales.repository.DeliveryChallanStore;
import com.setupsworks.marunthagam.modules.sales.repository.DeliveryChallanStore.Header;
import com.setupsworks.marunthagam.modules.sales.repository.DeliveryChallanStore.OrderLineLeft;
import com.setupsworks.marunthagam.modules.sales.repository.SalesOrderRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.modules.tenancy.api.FinancialYearLookup;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Delivery challans and dispatch (DOC-01, WHS-05, WHS-20): the goods of a confirmed sales order packed into parcels,
 * handed over (transporter, vehicle, L.R.) and acknowledged. Reading needs {@code sales.challan.view}; everything that
 * changes one needs {@code sales.challan.manage}. Tenant from the token only.
 *
 * <p>Rules this task set itself (⚠ Prakalya to confirm; also in the module AGENTS.md):
 * <ul>
 * <li>A challan is made from a CONFIRMED sales order, for some or all of its lines (partial fulfilment): per line the
 * quantity and free quantity may not pass what is left on the order after the live (not cancelled) challans. The order
 * row is locked while the challan is made so two people can't pack the same stock twice.</li>
 * <li>PACKED when created; DISPATCHED (transporter, vehicle and L.R. all optional: own delivery needs none) then
 * DELIVERED (who received it is required). The L.R. number can be added or corrected while DISPATCHED. A PACKED
 * challan can be CANCELLED with a reason, which gives its quantities back to the order; a dispatched one can't.</li>
 * <li>The challan is not a tax document and moves no stock: the invoice raised from it does (ChallanInvoiceService).</li>
 * <li>The date is today; the number is the "DC" series of the order's branch and financial year, taken in the same
 * transaction. The person must work at the order's branch. Idempotency-Key as for orders.</li>
 * <li>Listing shows the challans of every branch of the tenant.</li>
 * </ul>
 */
@Service
public class DeliveryChallanService {

    public static final String VIEW = "sales.challan.view";
    public static final String MANAGE = "sales.challan.manage";
    /** The number series document type (a platform list row added by V202612211500). */
    static final String DOC_TYPE = "DC";
    static final int MIN_SEARCH = 2;

    private final DeliveryChallanStore store;
    private final SalesOrderRepository orders;
    private final TransporterDirectory transporters;
    private final BranchDirectory branches;
    private final BranchAccess branchAccess;
    private final FinancialYearLookup years;
    private final NumberSeriesFacade numbers;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final DeliveryChallanProperties properties;
    private final DispatchCheckService checks;
    private final Clock clock;

    DeliveryChallanService(DeliveryChallanStore store, SalesOrderRepository orders, TransporterDirectory transporters,
            BranchDirectory branches, BranchAccess branchAccess, FinancialYearLookup years, NumberSeriesFacade numbers,
            PermissionChecker permissions, AuditRecorder audit, DeliveryChallanProperties properties, DispatchCheckService checks, Clock clock) {
        this.store = store;
        this.orders = orders;
        this.transporters = transporters;
        this.branches = branches;
        this.branchAccess = branchAccess;
        this.years = years;
        this.numbers = numbers;
        this.permissions = permissions;
        this.audit = audit;
        this.properties = properties;
        this.checks = checks;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ what the screens receive (quantities as text)

    @Schema(name = "DeliveryChallanSummary")
    public record ChallanSummary(UUID id, UUID branchId, String branchName, String docNo, LocalDate docDate,
            UUID orderId, String orderNo, UUID customerId, String customerName, String status, int parcels,
            int lineCount, String transporterName, String vehicleNo, String lrNo, Instant dispatchedAt,
            Instant deliveredAt, long version, UUID invoiceId, String invoiceNo) {
    }

    /** API_GUIDELINES.md page envelope. */
    @Schema(name = "DeliveryChallanPage")
    public record ChallanPage(List<ChallanSummary> items, int page, int size, long totalItems, int totalPages) {
    }

    @Schema(name = "DeliveryChallanCustomer")
    public record ChallanCustomer(UUID id, String code, String name) {
    }

    @Schema(name = "DeliveryChallanLine")
    public record ChallanLine(int lineNo, UUID orderLineId, UUID itemId, String itemCode, String itemName, String qty,
            String freeQty) {
    }

    @Schema(name = "DeliveryChallanDetail")
    public record ChallanDetail(UUID id, UUID branchId, String branchName, UUID fyId, String docNo, LocalDate docDate,
            UUID orderId, String orderNo, ChallanCustomer customer, String status, int parcels, String notes,
            UUID transporterId, String transporterName, String vehicleNo, String lrNo, LocalDate lrDate,
            Instant packedAt, Instant dispatchedAt, Instant deliveredAt, String receivedBy, Instant cancelledAt,
            String cancelReason, long version, List<ChallanLine> lines, List<String> checkers, UUID invoiceId,
            String invoiceNo) {
    }

    /** {@code replayed}: an earlier create with the same Idempotency-Key was returned. */
    public record Created(ChallanDetail challan, boolean replayed) {
    }

    @Schema(name = "DeliveryChallanBranchOption")
    public record BranchOption(UUID id, String name, String code, boolean headOffice) {
    }

    @Schema(name = "DeliveryChallanOptions")
    public record ChallanOptions(List<BranchOption> branches, int maxLines, int maxParcels, int notesMaxLength,
            int reasonMaxLength, List<String> statuses) {
    }

    /** One order line and what is left of it to pack. */
    @Schema(name = "DeliveryChallanPendingLine")
    public record PendingLine(UUID orderLineId, int lineNo, UUID itemId, String itemCode, String itemName,
            String ordered, String orderedFree, String packed, String packedFree, String left, String leftFree) {
    }

    @Schema(name = "DeliveryChallanPending")
    public record Pending(UUID orderId, String orderNo, String customerName, String orderStatus, UUID branchId,
            List<PendingLine> lines) {
    }

    public record NewLine(UUID orderLineId, String qty, String freeQty) {
    }

    public record NewChallan(UUID orderId, Integer parcels, String notes, List<NewLine> lines) {
    }

    public record Dispatch(UUID transporterId, String vehicleNo, String lrNo, LocalDate lrDate) {
    }

    public record Filters(String status, UUID customerId, UUID branchId, UUID orderId, String q, LocalDate from,
            LocalDate to) {
    }

    // ------------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public ChallanPage list(Filters f, int page, int size) {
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
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_CHALLAN_DATE_RANGE_INVALID",
                    "The 'from' date can't be after the 'to' date.");
        }
        String status = f.status() == null || f.status().isBlank() ? null : status(f.status()).name();
        DeliveryChallanStore.Filter filter = new DeliveryChallanStore.Filter(status, f.customerId(), f.branchId(),
                f.orderId(), search == null ? null : DeliveryChallanStore.likePattern(search), f.from(), f.to());
        long total = store.count(tenantId, filter);
        long offset = (long) page * size; // long maths: page * size from the query string must not wrap
        List<ChallanSummary> rows = offset >= total ? List.of()
                : store.page(tenantId, filter, (int) offset, size).stream().map(DeliveryChallanService::summary).toList();
        return new ChallanPage(rows, page, size, total, (int) ((total + size - 1) / size));
    }

    @Transactional(readOnly = true)
    public ChallanDetail get(UUID id) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        return detail(tenantId, find(tenantId, id, false));
    }

    @Transactional(readOnly = true)
    public ChallanOptions options() {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        return new ChallanOptions(
                usableBranches(tenantId).stream().map(b -> new BranchOption(b.id(), b.name(), b.code(), b.headOffice()))
                        .toList(),
                properties.maxLines(), DeliveryChallanRules.PARCELS_MAX, DeliveryChallanRules.NOTES_MAX,
                DeliveryChallanRules.REASON_MAX,
                Arrays.stream(DeliveryChallanStatus.values()).map(Enum::name).toList());
    }

    /** What is left to pack on an order (also the backorder view of WHS-02). Needs sales.challan.manage. */
    @Transactional(readOnly = true)
    public Pending pending(UUID orderId) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        SalesOrder order = orders.findByTenantIdAndId(tenantId, orderId).orElseThrow(() -> new MarunthagamException(
                HttpStatus.NOT_FOUND, "SALES_ORDER_NOT_FOUND", "This sales order doesn't exist."));
        List<PendingLine> lines = store.orderLinesLeft(tenantId, orderId).stream().map(l -> new PendingLine(
                l.orderLineId(), l.lineNo(), l.itemId(), l.itemCode(), l.itemName(), qty(l.qty()), qty(l.freeQty()),
                qty(l.packedQty()), qty(l.packedFreeQty()), qty(l.qty().subtract(l.packedQty())),
                qty(l.freeQty().subtract(l.packedFreeQty())))).toList();
        return new Pending(order.getId(), order.getDocNo(), order.getCustomerName(), order.getStatus().name(), order.getBranchId(), lines);
    }

    // ------------------------------------------------------------------ writes

    @Transactional
    public Created create(NewChallan cmd, UUID idempotencyKey) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        if (idempotencyKey != null) {
            Header earlier = store.findByIdempotencyKey(tenantId, idempotencyKey).orElse(null);
            if (earlier != null) {
                return replay(tenantId, earlier, cmd);
            }
        }
        int parcels = DeliveryChallanRules.parcels(cmd.parcels());
        String notes = SalesOrderRules.clean(cmd.notes());
        if (cmd.lines() == null || cmd.lines().isEmpty()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_CHALLAN_LINES_REQUIRED",
                    "Choose at least one medicine to pack.").setProperty("field", "lines");
        }
        if (cmd.lines().size() > properties.maxLines()) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_CHALLAN_TOO_MANY_LINES",
                    "A challan can have at most " + properties.maxLines() + " medicines. Make two challans.")
                    .setProperty("field", "lines");
        }
        // Lock the order: two challans for the same order are made one after the other, never side by side.
        SalesOrder order = orders.findForUpdate(tenantId, cmd.orderId()).orElseThrow(() -> new MarunthagamException(
                HttpStatus.NOT_FOUND, "SALES_ORDER_NOT_FOUND", "This sales order doesn't exist."));
        if (order.getStatus() != SalesOrderStatus.CONFIRMED) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_CHALLAN_ORDER_NOT_CONFIRMED",
                    "Only a confirmed order can be packed. This one is " + order.getStatus().name().toLowerCase(Locale.ROOT) + ".");
        }
        if (usableBranches(tenantId).stream().noneMatch(b -> b.id().equals(order.getBranchId()))) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_CHALLAN_BRANCH_INVALID",
                    "This order belongs to a branch you don't work at.");
        }
        Map<UUID, OrderLineLeft> left = new HashMap<>();
        store.orderLinesLeft(tenantId, order.getId()).forEach(l -> left.put(l.orderLineId(), l));
        Set<UUID> seen = new HashSet<>();
        List<DeliveryChallanStore.NewLine> lines = new ArrayList<>();
        for (int i = 0; i < cmd.lines().size(); i++) {
            NewLine l = cmd.lines().get(i);
            OrderLineLeft ol = l.orderLineId() == null ? null : left.get(l.orderLineId());
            if (ol == null) {
                throw new MarunthagamException(HttpStatus.NOT_FOUND, "SALES_CHALLAN_LINE_NOT_FOUND",
                        "This line isn't on the order.").setProperty("field", "lines[" + i + "].orderLineId");
            }
            if (!seen.add(l.orderLineId())) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_CHALLAN_DUPLICATE_LINE",
                        "This medicine is already on the challan.").setProperty("field", "lines[" + i + "].orderLineId");
            }
            BigDecimal qty = SalesOrderRules.qty(l.qty(), "lines[" + i + "].qty");
            BigDecimal free = SalesOrderRules.freeQty(l.freeQty(), "lines[" + i + "].freeQty");
            BigDecimal qtyLeft = ol.qty().subtract(ol.packedQty());
            BigDecimal freeLeft = ol.freeQty().subtract(ol.packedFreeQty());
            if (qty.compareTo(qtyLeft) > 0) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_CHALLAN_QTY_EXCEEDS_ORDER",
                        ol.itemName() + ": only " + qty(qtyLeft) + " is left to pack on the order.")
                        .setProperty("field", "lines[" + i + "].qty");
            }
            if (free.compareTo(freeLeft) > 0) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_CHALLAN_QTY_EXCEEDS_ORDER",
                        ol.itemName() + ": only " + qty(freeLeft) + " free is left to pack on the order.")
                        .setProperty("field", "lines[" + i + "].freeQty");
            }
            lines.add(new DeliveryChallanStore.NewLine(ol.orderLineId(), ol.itemId(), qty, free));
        }
        LocalDate docDate = LocalDate.now(clock);
        UUID fyId = years.forBranchOn(order.getBranchId(), docDate).orElseThrow(() -> new MarunthagamException(
                HttpStatus.UNPROCESSABLE_ENTITY, "SALES_CHALLAN_NO_FINANCIAL_YEAR",
                "There is no financial year for today's date. Ask the owner to set up the books.")).id();
        String docNo = numbers.next(order.getBranchId(), DOC_TYPE, fyId, null).number();
        UUID id;
        try {
            id = store.insert(new DeliveryChallanStore.NewChallan(tenantId, order.getBranchId(), fyId, docNo, docDate,
                    order.getId(), order.getCustomerId(), parcels, notes, idempotencyKey, userId, clock.instant()), lines);
        } catch (DuplicateKeyException e) {
            Header earlier = idempotencyKey == null ? null : store.findByIdempotencyKey(tenantId, idempotencyKey).orElse(null);
            if (earlier == null) {
                throw e;
            }
            return replay(tenantId, earlier, cmd);
        }
        ChallanDetail created = detail(tenantId, find(tenantId, id, false));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.DELIVERY_CHALLAN, id,
                "Delivery challan " + docNo + " for order " + order.getDocNo()).after(snapshot(created)));
        return new Created(created, false);
    }

    /** PACKED to DISPATCHED. {@code ifMatch} is the version the screen last read. */
    @Transactional
    public ChallanDetail dispatch(UUID id, Dispatch cmd, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Header c = find(tenantId, id, true);
        checkVersion(c, ifMatch);
        if (!status(c.status()).canDispatch()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "SALES_CHALLAN_NOT_PACKED",
                    "Only a packed challan can be dispatched. This one is " + c.status().toLowerCase(Locale.ROOT) + ".");
        }
        String vehicle = DeliveryChallanRules.vehicle(cmd.vehicleNo());
        String lr = DeliveryChallanRules.lrNo(cmd.lrNo());
        DeliveryChallanRules.checkLrDate(cmd.lrDate(), c.docDate());
        if (cmd.lrDate() != null && lr == null) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_CHALLAN_LR_INVALID",
                    "Enter the L.R. number as well, or leave the L.R. date out.").setProperty("field", "lrNo");
        }
        if (cmd.transporterId() != null) {
            TransporterRef t = transporters.find(tenantId, cmd.transporterId()).orElseThrow(() -> new MarunthagamException(
                    HttpStatus.UNPROCESSABLE_ENTITY, "SALES_CHALLAN_TRANSPORTER_INVALID",
                    "This transporter doesn't exist.").setProperty("field", "transporterId"));
            if (!t.active()) {
                throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "SALES_CHALLAN_TRANSPORTER_INVALID",
                        t.name() + " is not active. Choose another transporter.").setProperty("field", "transporterId");
            }
        }
        UUID userId = TenantContext.userId().orElse(null);
        store.markDispatched(tenantId, id, cmd.transporterId(), vehicle, lr, cmd.lrDate(), userId, clock.instant());
        ChallanDetail after = detail(tenantId, find(tenantId, id, false));
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.DELIVERY_CHALLAN, id,
                "Dispatched delivery challan " + c.docNo()).before(Map.of("status", c.status()))
                .after(dispatchSnapshot(after)));
        return after;
    }

    /** Adds or corrects the L.R. number and date of a dispatched challan (WHS-20). */
    @Transactional
    public ChallanDetail updateLr(UUID id, String lrNoText, LocalDate lrDate, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Header c = find(tenantId, id, true);
        checkVersion(c, ifMatch);
        if (!status(c.status()).canUpdateLr()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "SALES_CHALLAN_NOT_DISPATCHED",
                    "The L.R. number can be changed only while the challan is dispatched.");
        }
        String lr = DeliveryChallanRules.lrNo(lrNoText);
        if (lr == null) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_CHALLAN_LR_INVALID", "Enter the L.R. number.")
                    .setProperty("field", "lrNo");
        }
        DeliveryChallanRules.checkLrDate(lrDate, c.docDate());
        UUID userId = TenantContext.userId().orElse(null);
        store.updateLr(tenantId, id, lr, lrDate, userId, clock.instant());
        ChallanDetail after = detail(tenantId, find(tenantId, id, false));
        Map<String, Object> before = new LinkedHashMap<>();
        before.put("lrNo", c.lrNo());
        before.put("lrDate", c.lrDate() == null ? null : c.lrDate().toString());
        Map<String, Object> now = new LinkedHashMap<>();
        now.put("lrNo", lr);
        now.put("lrDate", lrDate == null ? null : lrDate.toString());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.DELIVERY_CHALLAN, id,
                "Updated the L.R. of delivery challan " + c.docNo()).before(before).after(now));
        return after;
    }

    /** DISPATCHED to DELIVERED: the customer's acknowledgement, with who received it. */
    @Transactional
    public ChallanDetail deliver(UUID id, String receivedByText, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Header c = find(tenantId, id, true);
        checkVersion(c, ifMatch);
        if (!status(c.status()).canDeliver()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "SALES_CHALLAN_NOT_DISPATCHED",
                    "Only a dispatched challan can be marked delivered. This one is "
                            + c.status().toLowerCase(Locale.ROOT) + ".");
        }
        String receivedBy = DeliveryChallanRules.receivedBy(receivedByText);
        UUID userId = TenantContext.userId().orElse(null);
        store.markDelivered(tenantId, id, receivedBy, userId, clock.instant());
        ChallanDetail after = detail(tenantId, find(tenantId, id, false));
        Map<String, Object> now = new LinkedHashMap<>();
        now.put("status", after.status());
        now.put("deliveredAt", after.deliveredAt().toString());
        now.put("receivedBy", receivedBy);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.DELIVERY_CHALLAN, id,
                "Delivered challan " + c.docNo()).before(Map.of("status", c.status())).after(now));
        return after;
    }

    /** PACKED to CANCELLED, with a reason; its quantities go back to the order. */
    @Transactional
    public ChallanDetail cancel(UUID id, String reasonText, String ifMatch) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Header c = find(tenantId, id, true);
        checkVersion(c, ifMatch);
        if (!status(c.status()).canCancel()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "SALES_CHALLAN_NOT_CANCELLABLE",
                    "Only a packed challan can be cancelled. This one is " + c.status().toLowerCase(Locale.ROOT) + ".");
        }
        String reason = SalesOrderRules.clean(reasonText);
        if (reason == null || reason.length() > DeliveryChallanRules.REASON_MAX) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_CHALLAN_REASON_INVALID",
                    "Say why you are cancelling, in up to " + DeliveryChallanRules.REASON_MAX + " characters.")
                    .setProperty("field", "reason");
        }
        UUID userId = TenantContext.userId().orElse(null);
        store.markCancelled(tenantId, id, reason, userId, clock.instant());
        ChallanDetail after = detail(tenantId, find(tenantId, id, false));
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.DELIVERY_CHALLAN, id,
                "Cancelled delivery challan " + c.docNo()).before(Map.of("status", c.status()))
                .after(Map.of("status", after.status(), "cancelReason", reason)));
        return after;
    }

    // ------------------------------------------------------------------ helpers

    private Created replay(UUID tenantId, Header earlier, NewChallan cmd) {
        if (!earlier.orderId().equals(cmd.orderId())) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "COMMON_IDEMPOTENCY_MISMATCH",
                    "This request was already used for a different delivery challan.");
        }
        return new Created(detail(tenantId, earlier), true);
    }

    List<BranchSummary> usableBranches(UUID tenantId) {
        List<BranchSummary> all = branches.branches(tenantId);
        Set<UUID> usable = branchAccess.usable(tenantId, TenantContext.userId().orElse(null),
                all.stream().map(BranchSummary::id).toList());
        return all.stream().filter(b -> usable.contains(b.id())).toList();
    }

    private Header find(UUID tenantId, UUID id, boolean forUpdate) {
        return store.find(tenantId, id, forUpdate).orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND,
                "SALES_CHALLAN_NOT_FOUND", "This delivery challan doesn't exist."));
    }

    private static void checkVersion(Header c, String ifMatch) {
        if (Versions.fromIfMatch(ifMatch) != c.version()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
    }

    private static DeliveryChallanStatus status(String text) {
        try {
            return DeliveryChallanStatus.valueOf(text.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_CHALLAN_STATUS_INVALID",
                    "Status must be one of " + Arrays.stream(DeliveryChallanStatus.values()).map(Enum::name)
                            .collect(Collectors.joining(", ")) + ".").setProperty("field", "status");
        }
    }

    private ChallanDetail detail(UUID tenantId, Header h) {
        List<ChallanLine> lines = store.lines(tenantId, h.id()).stream().map(l -> new ChallanLine(l.lineNo(),
                l.orderLineId(), l.itemId(), l.itemCode(), l.itemName(), qty(l.qty()), qty(l.freeQty()))).toList();
        return new ChallanDetail(h.id(), h.branchId(), h.branchName(), h.fyId(), h.docNo(), h.docDate(), h.orderId(),
                h.orderNo(), new ChallanCustomer(h.customerId(), h.customerCode(), h.customerName()), h.status(),
                h.parcels(), h.notes(), h.transporterId(), h.transporterName(), h.vehicleNo(), h.lrNo(), h.lrDate(),
                h.packedAt(), h.dispatchedAt(), h.deliveredAt(), h.receivedBy(), h.cancelledAt(), h.cancelReason(),
                h.version(), lines, checks.checkerNames(tenantId, h.id()), h.invoiceId(), h.invoiceNo());
    }

    private static ChallanSummary summary(Header h) {
        return new ChallanSummary(h.id(), h.branchId(), h.branchName(), h.docNo(), h.docDate(), h.orderId(),
                h.orderNo(), h.customerId(), h.customerName(), h.status(), h.parcels(), h.lineCount(),
                h.transporterName(), h.vehicleNo(), h.lrNo(), h.dispatchedAt(), h.deliveredAt(), h.version(), h.invoiceId(),
                h.invoiceNo());
    }

    private static String qty(BigDecimal v) {
        return v.setScale(SalesOrderRules.QTY_SCALE, RoundingMode.HALF_UP).toPlainString();
    }

    private static Map<String, Object> snapshot(ChallanDetail c) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("docNo", c.docNo());
        m.put("status", c.status());
        m.put("branchId", c.branchId().toString());
        m.put("orderId", c.orderId().toString());
        m.put("customerId", c.customer().id().toString());
        m.put("docDate", c.docDate().toString());
        m.put("parcels", c.parcels());
        List<Map<String, String>> lines = new ArrayList<>();
        for (ChallanLine l : c.lines()) {
            Map<String, String> line = new LinkedHashMap<>();
            line.put("orderLineId", l.orderLineId().toString());
            line.put("itemId", l.itemId().toString());
            line.put("qty", l.qty());
            line.put("freeQty", l.freeQty());
            lines.add(line);
        }
        m.put("lines", lines);
        return m;
    }

    private static Map<String, Object> dispatchSnapshot(ChallanDetail c) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("status", c.status());
        m.put("dispatchedAt", c.dispatchedAt().toString());
        m.put("transporterId", c.transporterId() == null ? null : c.transporterId().toString());
        m.put("vehicleNo", c.vehicleNo());
        m.put("lrNo", c.lrNo());
        return m;
    }
}
