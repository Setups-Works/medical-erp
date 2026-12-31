package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.common.persistence.SearchText;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.party.api.TransporterDirectory;
import com.setupsworks.marunthagam.modules.party.api.TransporterDirectory.TransporterRef;
import com.setupsworks.marunthagam.modules.sales.domain.DeliveryChallan;
import com.setupsworks.marunthagam.modules.sales.domain.DeliveryChallanRules;
import com.setupsworks.marunthagam.modules.sales.domain.DeliveryChallanStatus;
import com.setupsworks.marunthagam.modules.sales.domain.SaleBranch;
import com.setupsworks.marunthagam.modules.sales.domain.SaleItem;
import com.setupsworks.marunthagam.modules.sales.domain.SalesOrder;
import com.setupsworks.marunthagam.modules.sales.domain.SalesOrderRules;
import com.setupsworks.marunthagam.modules.sales.domain.SalesOrderStatus;
import com.setupsworks.marunthagam.modules.sales.domain.Transporter;
import com.setupsworks.marunthagam.modules.sales.dto.request.DeliveryChallanCancelRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.DeliveryChallanCreateRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.DeliveryChallanDeliverRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.DeliveryChallanDispatchRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.DeliveryChallanFilter;
import com.setupsworks.marunthagam.modules.sales.dto.request.DeliveryChallanLineRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.DeliveryChallanLrRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.DeliveryChallanBranchResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.DeliveryChallanDetailResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.DeliveryChallanLineResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.DeliveryChallanOptionsResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.DeliveryChallanPageResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.DeliveryChallanPendingLineResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.DeliveryChallanPendingResponse;
import com.setupsworks.marunthagam.modules.sales.mapper.DeliveryChallanMapper;
import com.setupsworks.marunthagam.modules.sales.mapper.SalesText;
import com.setupsworks.marunthagam.modules.sales.repository.DeliveryChallanRepository;
import com.setupsworks.marunthagam.modules.sales.repository.DeliveryChallanRepository.OrderLineLeft;
import com.setupsworks.marunthagam.modules.sales.repository.SaleReferences;
import com.setupsworks.marunthagam.modules.sales.repository.SalesOrderRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.modules.tenancy.api.FinancialYearLookup;
import com.setupsworks.marunthagam.modules.tenancy.api.NumberSeriesFacade;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.data.domain.Page;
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

    private static final UUID NO_ID = new UUID(0, 0);
    private static final LocalDate LAST_DAY = LocalDate.of(9999, 12, 31);

    private final DeliveryChallanRepository challans;
    private final DeliveryChallanMapper mapper;
    private final SaleReferences references;
    private final SalesOrderRepository orders;
    private final TransporterDirectory transporters;
    private final BranchDirectory branches;
    private final BranchAccess branchAccess;
    private final FinancialYearLookup years;
    private final NumberSeriesFacade numbers;
    private final AuditRecorder audit;
    private final DeliveryChallanProperties properties;
    private final DispatchCheckService checks;
    private final Clock clock;

    DeliveryChallanService(DeliveryChallanRepository challans, DeliveryChallanMapper mapper, SaleReferences references, SalesOrderRepository orders, TransporterDirectory transporters,
            BranchDirectory branches, BranchAccess branchAccess, FinancialYearLookup years, NumberSeriesFacade numbers,
            AuditRecorder audit, DeliveryChallanProperties properties, DispatchCheckService checks, Clock clock) {
        this.challans = challans;
        this.mapper = mapper;
        this.references = references;
        this.orders = orders;
        this.transporters = transporters;
        this.branches = branches;
        this.branchAccess = branchAccess;
        this.years = years;
        this.numbers = numbers;
        this.audit = audit;
        this.properties = properties;
        this.checks = checks;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ what the screens receive (quantities as text)

    /** {@code replayed}: an earlier create with the same Idempotency-Key was returned. */
    public record Created(DeliveryChallanDetailResponse challan, boolean replayed) {
    }

    // ------------------------------------------------------------------ reads

    @Transactional(readOnly = true)
    public DeliveryChallanPageResponse list(DeliveryChallanFilter f, int page, int size) {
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
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_CHALLAN_DATE_RANGE_INVALID",
                    "The 'from' date can't be after the 'to' date.");
        }
        List<DeliveryChallanStatus> states = f.status() == null || f.status().isBlank() ? List.of(DeliveryChallanStatus.values()) : List.of(status(f.status()));
        Page<DeliveryChallan> found = challans.search(tenantId, new DeliveryChallanRepository.Filter(states, f.customerId() == null, orNone(f.customerId()),
                f.branchId() == null, orNone(f.branchId()), f.orderId() == null, orNone(f.orderId()), search == null ? "%" : SearchText.contains(search),
                f.from() == null ? LocalDate.EPOCH : f.from(), f.to() == null ? LAST_DAY : f.to()), Paging.at(page, size));
        return new DeliveryChallanPageResponse(found.map(mapper::toSummary).getContent(), page, size, found.getTotalElements(), found.getTotalPages());
    }

    private static UUID orNone(UUID id) {
        return id == null ? NO_ID : id;
    }

    @Transactional(readOnly = true)
    public DeliveryChallanDetailResponse get(UUID id) {
        UUID tenantId = TenantContext.requireTenantId();
        return detail(found(challans.findByTenantIdAndId(tenantId, id)));
    }

    @Transactional(readOnly = true)
    public DeliveryChallanOptionsResponse options() {
        UUID tenantId = TenantContext.requireTenantId();
        return new DeliveryChallanOptionsResponse(
                usableBranches(tenantId).stream().map(b -> new DeliveryChallanBranchResponse(b.id(), b.name(), b.code(), b.headOffice()))
                        .toList(),
                properties.maxLines(), DeliveryChallanRules.PARCELS_MAX, DeliveryChallanRules.NOTES_MAX,
                DeliveryChallanRules.REASON_MAX,
                Arrays.stream(DeliveryChallanStatus.values()).map(Enum::name).toList());
    }

    /** What is left to pack on an order (also the backorder view of WHS-02). Needs sales.challan.manage. */
    @Transactional(readOnly = true)
    public DeliveryChallanPendingResponse pending(UUID orderId) {
        UUID tenantId = TenantContext.requireTenantId();
        SalesOrder order = orders.findByTenantIdAndId(tenantId, orderId).orElseThrow(() -> new MarunthagamException(
                ErrorKind.NOT_FOUND, "SALES_ORDER_NOT_FOUND", "This sales order doesn't exist."));
        List<DeliveryChallanPendingLineResponse> lines = challans.findOrderLinesLeft(tenantId, orderId).stream().map(mapper::toPending).toList();
        return new DeliveryChallanPendingResponse(order.getId(), order.getDocNo(), order.getCustomerName(), order.getStatus().name(), order.getBranchId(), lines);
    }

    // ------------------------------------------------------------------ writes

    @Transactional
    public Created create(DeliveryChallanCreateRequest cmd, UUID idempotencyKey) {
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElse(null);
        if (idempotencyKey != null) {
            // The same key sent twice at the same moment waits here, then gets the challan the first one made.
            challans.lockKey("delivery-challan:" + tenantId + ":" + idempotencyKey);
            DeliveryChallan earlier = challans.findByTenantIdAndIdempotencyKey(tenantId, idempotencyKey).orElse(null);
            if (earlier != null) {
                return replay(earlier, cmd);
            }
        }
        int parcels = DeliveryChallanRules.parcels(cmd.parcels());
        String notes = SalesOrderRules.clean(cmd.notes());
        if (cmd.lines() == null || cmd.lines().isEmpty()) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_CHALLAN_LINES_REQUIRED",
                    "Choose at least one medicine to pack.").setProperty("field", "lines");
        }
        if (cmd.lines().size() > properties.maxLines()) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_CHALLAN_TOO_MANY_LINES",
                    "A challan can have at most " + properties.maxLines() + " medicines. Make two challans.")
                    .setProperty("field", "lines");
        }
        // Lock the order: two challans for the same order are made one after the other, never side by side.
        SalesOrder order = orders.findForUpdate(tenantId, cmd.orderId()).orElseThrow(() -> new MarunthagamException(
                ErrorKind.NOT_FOUND, "SALES_ORDER_NOT_FOUND", "This sales order doesn't exist."));
        if (order.getStatus() != SalesOrderStatus.CONFIRMED) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "SALES_CHALLAN_ORDER_NOT_CONFIRMED",
                    "Only a confirmed order can be packed. This one is " + order.getStatus().name().toLowerCase(Locale.ROOT) + ".");
        }
        if (usableBranches(tenantId).stream().noneMatch(b -> b.id().equals(order.getBranchId()))) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "SALES_CHALLAN_BRANCH_INVALID",
                    "This order belongs to a branch you don't work at.");
        }
        Map<UUID, OrderLineLeft> left = new HashMap<>();
        challans.findOrderLinesLeft(tenantId, order.getId()).forEach(l -> left.put(l.getOrderLineId(), l));
        Set<UUID> seen = new HashSet<>();
        List<DeliveryChallan.Line> lines = new ArrayList<>();
        for (int i = 0; i < cmd.lines().size(); i++) {
            DeliveryChallanLineRequest l = cmd.lines().get(i);
            OrderLineLeft ol = l.orderLineId() == null ? null : left.get(l.orderLineId());
            if (ol == null) {
                throw new MarunthagamException(ErrorKind.NOT_FOUND, "SALES_CHALLAN_LINE_NOT_FOUND",
                        "This line isn't on the order.").setProperty("field", "lines[" + i + "].orderLineId");
            }
            if (!seen.add(l.orderLineId())) {
                throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "SALES_CHALLAN_DUPLICATE_LINE",
                        "This medicine is already on the challan.").setProperty("field", "lines[" + i + "].orderLineId");
            }
            BigDecimal qty = SalesOrderRules.qty(l.qty(), "lines[" + i + "].qty");
            BigDecimal free = SalesOrderRules.freeQty(l.freeQty(), "lines[" + i + "].freeQty");
            BigDecimal qtyLeft = ol.getQty().subtract(ol.getPackedQty());
            BigDecimal freeLeft = ol.getFreeQty().subtract(ol.getPackedFreeQty());
            if (qty.compareTo(qtyLeft) > 0) {
                throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "SALES_CHALLAN_QTY_EXCEEDS_ORDER",
                        ol.getItemName() + ": only " + SalesText.quantity(qtyLeft) + " is left to pack on the order.")
                        .setProperty("field", "lines[" + i + "].qty");
            }
            if (free.compareTo(freeLeft) > 0) {
                throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "SALES_CHALLAN_QTY_EXCEEDS_ORDER",
                        ol.getItemName() + ": only " + SalesText.quantity(freeLeft) + " free is left to pack on the order.")
                        .setProperty("field", "lines[" + i + "].freeQty");
            }
            lines.add(new DeliveryChallan.Line(ol.getOrderLineId(), references.of(SaleItem.class, ol.getItemId()), qty, free));
        }
        LocalDate docDate = LocalDate.now(clock);
        UUID fyId = years.forBranchOn(order.getBranchId(), docDate).orElseThrow(() -> new MarunthagamException(
                ErrorKind.RULE_VIOLATION, "SALES_CHALLAN_NO_FINANCIAL_YEAR",
                "There is no financial year for today's date. Ask the owner to set up the books.")).id();
        String docNo = numbers.next(order.getBranchId(), DOC_TYPE, fyId, null).number();
        DeliveryChallan made = challans.saveAndFlush(new DeliveryChallan(order, references.of(SaleBranch.class, order.getBranchId()),
                new DeliveryChallan.Number(fyId, docNo, docDate, idempotencyKey), parcels, notes, lines, userId, clock.instant()));
        DeliveryChallanDetailResponse created = detail(made);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.DELIVERY_CHALLAN, made.getId(),
                "Delivery challan " + docNo + " for order " + order.getDocNo()).after(snapshot(created)));
        return new Created(created, false);
    }

    /** PACKED to DISPATCHED. {@code ifMatch} is the version the screen last read. */
    @Transactional
    public DeliveryChallanDetailResponse dispatch(UUID id, DeliveryChallanDispatchRequest cmd, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        DeliveryChallan c = found(challans.findForUpdate(tenantId, id));
        checkVersion(c, version);
        if (!c.getStatus().canDispatch()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "SALES_CHALLAN_NOT_PACKED",
                    "Only a packed challan can be dispatched. This one is " + c.getStatus().name().toLowerCase(Locale.ROOT) + ".");
        }
        String vehicle = DeliveryChallanRules.vehicle(cmd.vehicleNo());
        String lr = DeliveryChallanRules.lrNo(cmd.lrNo());
        DeliveryChallanRules.checkLrDate(cmd.lrDate(), c.getDocDate());
        if (cmd.lrDate() != null && lr == null) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_CHALLAN_LR_INVALID",
                    "Enter the L.R. number as well, or leave the L.R. date out.").setProperty("field", "lrNo");
        }
        if (cmd.transporterId() != null) {
            TransporterRef t = transporters.find(tenantId, cmd.transporterId()).orElseThrow(() -> new MarunthagamException(
                    ErrorKind.RULE_VIOLATION, "SALES_CHALLAN_TRANSPORTER_INVALID",
                    "This transporter doesn't exist.").setProperty("field", "transporterId"));
            if (!t.active()) {
                throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "SALES_CHALLAN_TRANSPORTER_INVALID",
                        t.name() + " is not active. Choose another transporter.").setProperty("field", "transporterId");
            }
        }
        UUID userId = TenantContext.userId().orElse(null);
        Map<String, Object> before = Map.of("status", c.getStatus().name());
        c.dispatch(cmd.transporterId() == null ? null : references.of(Transporter.class, cmd.transporterId()), vehicle, lr, cmd.lrDate(), userId, clock.instant());
        DeliveryChallanDetailResponse after = saved(c);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.DELIVERY_CHALLAN, id,
                "Dispatched delivery challan " + c.getDocNo()).before(before)
                .after(dispatchSnapshot(after)));
        return after;
    }

    /** Adds or corrects the L.R. number and date of a dispatched challan (WHS-20). */
    @Transactional
    public DeliveryChallanDetailResponse updateLr(UUID id, DeliveryChallanLrRequest in, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        DeliveryChallan c = found(challans.findForUpdate(tenantId, id));
        checkVersion(c, version);
        if (!c.getStatus().canUpdateLr()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "SALES_CHALLAN_NOT_DISPATCHED",
                    "The L.R. number can be changed only while the challan is dispatched.");
        }
        String lr = DeliveryChallanRules.lrNo(in.lrNo());
        if (lr == null) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_CHALLAN_LR_INVALID", "Enter the L.R. number.")
                    .setProperty("field", "lrNo");
        }
        DeliveryChallanRules.checkLrDate(in.lrDate(), c.getDocDate());
        UUID userId = TenantContext.userId().orElse(null);
        Map<String, Object> before = new LinkedHashMap<>();
        before.put("lrNo", c.getLrNo());
        before.put("lrDate", c.getLrDate() == null ? null : c.getLrDate().toString());
        c.changeLr(lr, in.lrDate(), userId, clock.instant());
        DeliveryChallanDetailResponse after = saved(c);
        Map<String, Object> now = new LinkedHashMap<>();
        now.put("lrNo", lr);
        now.put("lrDate", in.lrDate() == null ? null : in.lrDate().toString());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.DELIVERY_CHALLAN, id,
                "Updated the L.R. of delivery challan " + c.getDocNo()).before(before).after(now));
        return after;
    }

    /** DISPATCHED to DELIVERED: the customer's acknowledgement, with who received it. */
    @Transactional
    public DeliveryChallanDetailResponse deliver(UUID id, DeliveryChallanDeliverRequest in, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        DeliveryChallan c = found(challans.findForUpdate(tenantId, id));
        checkVersion(c, version);
        if (!c.getStatus().canDeliver()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "SALES_CHALLAN_NOT_DISPATCHED",
                    "Only a dispatched challan can be marked delivered. This one is "
                            + c.getStatus().name().toLowerCase(Locale.ROOT) + ".");
        }
        String receivedBy = DeliveryChallanRules.receivedBy(in.receivedBy());
        UUID userId = TenantContext.userId().orElse(null);
        Map<String, Object> before = Map.of("status", c.getStatus().name());
        c.deliver(receivedBy, userId, clock.instant());
        DeliveryChallanDetailResponse after = saved(c);
        Map<String, Object> now = new LinkedHashMap<>();
        now.put("status", after.status());
        now.put("deliveredAt", after.deliveredAt().toString());
        now.put("receivedBy", receivedBy);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.DELIVERY_CHALLAN, id,
                "Delivered challan " + c.getDocNo()).before(before).after(now));
        return after;
    }

    /** PACKED to CANCELLED, with a reason; its quantities go back to the order. */
    @Transactional
    public DeliveryChallanDetailResponse cancel(UUID id, DeliveryChallanCancelRequest in, long version) {
        UUID tenantId = TenantContext.requireTenantId();
        DeliveryChallan c = found(challans.findForUpdate(tenantId, id));
        checkVersion(c, version);
        if (!c.getStatus().canCancel()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "SALES_CHALLAN_NOT_CANCELLABLE",
                    "Only a packed challan can be cancelled. This one is " + c.getStatus().name().toLowerCase(Locale.ROOT) + ".");
        }
        String reason = SalesOrderRules.clean(in.reason());
        if (reason == null || reason.length() > DeliveryChallanRules.REASON_MAX) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_CHALLAN_REASON_INVALID",
                    "Say why you are cancelling, in up to " + DeliveryChallanRules.REASON_MAX + " characters.")
                    .setProperty("field", "reason");
        }
        UUID userId = TenantContext.userId().orElse(null);
        Map<String, Object> before = Map.of("status", c.getStatus().name());
        c.cancel(reason, userId, clock.instant());
        DeliveryChallanDetailResponse after = saved(c);
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.DELIVERY_CHALLAN, id,
                "Cancelled delivery challan " + c.getDocNo()).before(before)
                .after(Map.of("status", after.status(), "cancelReason", reason)));
        return after;
    }

    // ------------------------------------------------------------------ helpers

    private Created replay(DeliveryChallan earlier, DeliveryChallanCreateRequest cmd) {
        if (!earlier.getOrderId().equals(cmd.orderId())) {
            throw new MarunthagamException(ErrorKind.RULE_VIOLATION, "COMMON_IDEMPOTENCY_MISMATCH",
                    "This request was already used for a different delivery challan.");
        }
        return new Created(detail(earlier), true);
    }

    List<BranchSummary> usableBranches(UUID tenantId) {
        List<BranchSummary> all = branches.branches(tenantId);
        Set<UUID> usable = branchAccess.usable(tenantId, TenantContext.userId().orElse(null),
                all.stream().map(BranchSummary::id).toList());
        return all.stream().filter(b -> usable.contains(b.id())).toList();
    }

    private static DeliveryChallan found(Optional<DeliveryChallan> challan) {
        return challan.orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND,
                "SALES_CHALLAN_NOT_FOUND", "This delivery challan doesn't exist."));
    }

    private static void checkVersion(DeliveryChallan c, long version) {
        if (version != c.getVersion()) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "COMMON_VERSION_CONFLICT",
                    "Someone else changed this just now. Reload to see the latest and try again.");
        }
    }

    private static DeliveryChallanStatus status(String text) {
        try {
            return DeliveryChallanStatus.valueOf(text.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_CHALLAN_STATUS_INVALID",
                    "Status must be one of " + Arrays.stream(DeliveryChallanStatus.values()).map(Enum::name)
                            .collect(Collectors.joining(", ")) + ".").setProperty("field", "status");
        }
    }

    /** Writes the change now, so the answer carries the new version. */
    private DeliveryChallanDetailResponse saved(DeliveryChallan c) {
        challans.flush();
        return detail(c);
    }

    private DeliveryChallanDetailResponse detail(DeliveryChallan c) {
        return mapper.toDetail(c, checks.checkerNames(c.getTenantId(), c.getId()));
    }

    private static Map<String, Object> snapshot(DeliveryChallanDetailResponse c) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("docNo", c.docNo());
        m.put("status", c.status());
        m.put("branchId", c.branchId().toString());
        m.put("orderId", c.orderId().toString());
        m.put("customerId", c.customer().id().toString());
        m.put("docDate", c.docDate().toString());
        m.put("parcels", c.parcels());
        List<Map<String, String>> lines = new ArrayList<>();
        for (DeliveryChallanLineResponse l : c.lines()) {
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

    private static Map<String, Object> dispatchSnapshot(DeliveryChallanDetailResponse c) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("status", c.status());
        m.put("dispatchedAt", c.dispatchedAt().toString());
        m.put("transporterId", c.transporterId() == null ? null : c.transporterId().toString());
        m.put("vehicleNo", c.vehicleNo());
        m.put("lrNo", c.lrNo());
        return m;
    }
}
