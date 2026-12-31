package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.sales.domain.DeliveryOrder;
import com.setupsworks.marunthagam.modules.sales.domain.DeliveryRider;
import com.setupsworks.marunthagam.modules.sales.domain.DeliverySettlement;
import com.setupsworks.marunthagam.modules.sales.domain.DeliveryShift;
import com.setupsworks.marunthagam.modules.sales.domain.DeliveryStatus;
import com.setupsworks.marunthagam.modules.sales.domain.DeliveryZone;
import com.setupsworks.marunthagam.modules.sales.domain.FleetRecord;
import com.setupsworks.marunthagam.modules.sales.dto.request.DeliveryOrderRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.DeliveryRiderRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.DeliveryRiderStateRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.DeliverySettlementRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.DeliveryStatusRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.DeliveryBoardResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.DeliveryBranchResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.DeliveryQuoteResponse;
import com.setupsworks.marunthagam.modules.sales.mapper.HomeDeliveryMapper;
import com.setupsworks.marunthagam.modules.sales.repository.DeliveryOrderRepository;
import com.setupsworks.marunthagam.modules.sales.repository.DeliveryOrderRepository.CashHeld;
import com.setupsworks.marunthagam.modules.sales.repository.DeliveryRiderRepository;
import com.setupsworks.marunthagam.modules.sales.repository.DeliverySettlementRepository;
import com.setupsworks.marunthagam.modules.sales.repository.DeliveryShiftRepository;
import com.setupsworks.marunthagam.modules.sales.repository.DeliveryTrackingRepository;
import com.setupsworks.marunthagam.modules.sales.repository.DeliveryZoneRepository;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Home delivery (POS-18, DLV-01): orders, riders, status, cash on delivery and rider settlement. */
@Service
public class HomeDeliveryService {

    public static final String SETTLE = "sales.delivery.settle";

    private static final int SHOWN = 200;

    private final DeliveryOrderRepository orders;
    private final DeliveryRiderRepository riders;
    private final DeliveryShiftRepository shifts;
    private final DeliveryZoneRepository zones;
    private final DeliverySettlementRepository settlements;
    private final DeliveryTrackingRepository tracking;
    private final HomeDeliveryMapper mapper;
    private final BranchDirectory branches;
    private final BranchAccess branchAccess;
    private final AuditRecorder audit;
    private final Clock clock;

    HomeDeliveryService(DeliveryOrderRepository orders, DeliveryRiderRepository riders, DeliveryShiftRepository shifts,
            DeliveryZoneRepository zones, DeliverySettlementRepository settlements, DeliveryTrackingRepository tracking,
            HomeDeliveryMapper mapper, BranchDirectory branches, BranchAccess branchAccess, AuditRecorder audit, Clock clock) {
        this.orders = orders;
        this.riders = riders;
        this.shifts = shifts;
        this.zones = zones;
        this.settlements = settlements;
        this.tracking = tracking;
        this.mapper = mapper;
        this.branches = branches;
        this.branchAccess = branchAccess;
        this.audit = audit;
        this.clock = clock;
    }

    /** With no branch chosen only the branch list comes back. */
    @Transactional(readOnly = true)
    public DeliveryBoardResponse board(UUID branchId) {
        UUID tenantId = TenantContext.requireTenantId();
        Set<UUID> mine = mine(tenantId);
        List<DeliveryBranchResponse> choices = branches.branches(tenantId).stream().filter(b -> mine.contains(b.id()))
                .map(b -> new DeliveryBranchResponse(b.id(), b.name())).toList();
        if (branchId == null) {
            return new DeliveryBoardResponse(choices, List.of(), List.of());
        }
        requireBranch(tenantId, branchId);
        List<DeliveryRider> team = riders.findByBranch(tenantId, branchId);
        Map<UUID, DeliveryShift> hours = shifts.findByBranch(tenantId, branchId).stream().filter(DeliveryShift::isActive)
                .collect(Collectors.toMap(DeliveryShift::getId, Function.identity()));
        Map<UUID, BigDecimal> held = orders.findCashHeld(tenantId, branchId).stream()
                .collect(Collectors.toMap(CashHeld::getRiderId, CashHeld::getAmount));
        Map<UUID, String> riderNames = names(team);
        Map<UUID, String> zoneNames = names(zones.findByBranch(tenantId, branchId));
        return new DeliveryBoardResponse(choices,
                team.stream().map(r -> {
                    DeliveryShift shift = hours.get(r.getShiftId());
                    return mapper.toRider(r, held.getOrDefault(r.getId(), BigDecimal.ZERO), shift == null ? null : shift.getName(),
                            ShiftClock.onShift(shift, clock));
                }).toList(),
                orders.findBoard(tenantId, branchId, Paging.at(0, SHOWN)).stream()
                        .map(o -> mapper.toOrder(o, riderNames.get(o.getRiderId()), zoneNames.get(o.getZoneId()))).toList());
    }

    private static Map<UUID, String> names(List<? extends FleetRecord> records) {
        return records.stream().collect(Collectors.toMap(FleetRecord::getId, FleetRecord::getName));
    }

    @Transactional
    public void addRider(DeliveryRiderRequest in) {
        UUID tenantId = TenantContext.requireTenantId();
        requireBranch(tenantId, in.branchId());
        if (riders.existsByTenantIdAndBranchIdAndPhone(tenantId, in.branchId(), in.phone())) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "SALES_DELIVERY_RIDER_EXISTS",
                    "A rider with this mobile number already exists.");
        }
        DeliveryRider rider = new DeliveryRider(tenantId, in.branchId(), by(), clock.instant());
        rider.set(in.phone(), null, null, null);
        rider.rename(in.name().trim(), true, by(), clock.instant());
        riders.saveAndFlush(rider);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.DELIVERY_ORDER, rider.getId(), "Delivery rider added"));
    }

    @Transactional
    public void setRiderActive(UUID riderId, DeliveryRiderStateRequest in) {
        DeliveryRider rider = holdRider(TenantContext.requireTenantId(), riderId);
        rider.rename(rider.getName(), in.active(), by(), clock.instant());
        riders.flush();
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.DELIVERY_ORDER, riderId,
                "Delivery rider " + (in.active() ? "switched on" : "switched off")));
    }

    /** A posted bill's number sets the amount; without one the typed amount is used. */
    @Transactional
    public void create(DeliveryOrderRequest in) {
        UUID tenantId = TenantContext.requireTenantId();
        requireBranch(tenantId, in.branchId());
        String billNo = blankToNull(in.billNo());
        BigDecimal amount = in.amount() == null ? null : new BigDecimal(in.amount());
        if (billNo != null) {
            amount = orders.findBillTotal(tenantId, in.branchId(), billNo)
                    .orElseThrow(() -> new MarunthagamException(ErrorKind.NOT_FOUND, "SALES_DELIVERY_BILL_NOT_FOUND",
                            "No posted bill has that number in this branch."));
        }
        if (amount == null) {
            throw new MarunthagamException(ErrorKind.INVALID, "SALES_DELIVERY_AMOUNT", "Enter the bill number or the amount.");
        }
        String pincode = blankToNull(in.pincode());
        DeliveryZone zone = pincode == null ? null : zones.findByPincode(tenantId, in.branchId(), pincode).orElse(null);
        DeliveryOrder order = orders.saveAndFlush(new DeliveryOrder(tenantId, in.branchId(), new DeliveryOrder.Content(billNo,
                in.customerName().trim(), in.phone(), in.address().trim(), amount, in.cashOnDelivery(), blankToNull(in.note()),
                pincode, zone), by(), clock.instant()));
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.DELIVERY_ORDER, order.getId(), "Delivery order taken"));
    }

    @Transactional
    public void move(UUID orderId, DeliveryStatusRequest in) {
        UUID tenantId = TenantContext.requireTenantId();
        DeliveryOrder order = orders.findForUpdate(tenantId, orderId).orElseThrow(HomeDeliveryService::notFound);
        requireBranch(tenantId, order.getBranchId());
        DeliveryStatus before = order.getStatus();
        DeliveryStatus to = before.next().stream().filter(s -> s.name().equals(in.status())).findFirst()
                .orElseThrow(() -> new MarunthagamException(ErrorKind.CONFLICT, "SALES_DELIVERY_STATUS",
                        "This order cannot move to that status."));
        UUID rider = order.getRiderId();
        if (to == DeliveryStatus.ASSIGNED) {
            rider = in.riderId();
            if (rider == null || !riders.existsByTenantIdAndBranchIdAndIdAndActiveTrue(tenantId, order.getBranchId(), rider)) {
                throw new MarunthagamException(ErrorKind.INVALID, "SALES_DELIVERY_RIDER", "Choose an active rider.");
            }
        }
        order.move(to, rider, by(), clock.instant());
        orders.flush();
        if (before == DeliveryStatus.OUT && rider != null) {
            // The trip is over (DLV-02). The lock keeps a position from arriving just after it was removed.
            riders.findForUpdate(tenantId, rider);
            tracking.removeLocationIfDone(tenantId, rider);
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.DELIVERY_ORDER, orderId, "Delivery order marked " + to));
    }

    /**
     * The rider hands over all the cash they hold. The amount must equal it, so a delivery made meanwhile is never
     * settled unseen. A repeated key does nothing.
     */
    @Transactional
    public void settle(DeliverySettlementRequest in, UUID idempotencyKey) {
        UUID tenantId = TenantContext.requireTenantId();
        DeliveryRider rider = holdRider(tenantId, in.riderId());
        if (settlements.existsByTenantIdAndIdempotencyKey(tenantId, idempotencyKey)) {
            return;
        }
        BigDecimal held = orders.cashHeldBy(tenantId, rider.getId()).orElse(BigDecimal.ZERO);
        if (held.signum() <= 0 || held.compareTo(new BigDecimal(in.amount())) != 0) {
            throw new MarunthagamException(ErrorKind.CONFLICT, "SALES_DELIVERY_CASH_CHANGED",
                    "The cash this rider holds has changed. Check the figure and try again.");
        }
        DeliverySettlement made = settlements.saveAndFlush(new DeliverySettlement(rider, held, idempotencyKey, by(), clock.instant()));
        orders.settle(tenantId, rider.getId(), made.getId(), by(), clock.instant());
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.DELIVERY_ORDER, made.getId(),
                "Rider cash settled: " + held.toPlainString()));
    }

    /** What delivery to a PIN code costs, for the person taking the order to put on the bill (DLV-03). */
    @Transactional(readOnly = true)
    public DeliveryQuoteResponse quote(UUID branchId, String pincode, BigDecimal amount) {
        UUID tenantId = TenantContext.requireTenantId();
        requireBranch(tenantId, branchId);
        return zones.findByPincode(tenantId, branchId, pincode)
                .map(z -> new DeliveryQuoteResponse(z.getName(), z.chargeFor(amount), z.getFreeFrom()))
                .orElse(new DeliveryQuoteResponse(null, null, null));
    }

    // ---------------------------------------------------------------- helpers

    /** The rider, held for this change, once it is sure that the user may work in the branch. */
    private DeliveryRider holdRider(UUID tenantId, UUID riderId) {
        DeliveryRider rider = riders.findForUpdate(tenantId, riderId).orElseThrow(HomeDeliveryService::notFound);
        requireBranch(tenantId, rider.getBranchId());
        return rider;
    }

    private static UUID by() {
        return TenantContext.userId().orElse(null);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private Set<UUID> mine(UUID tenantId) {
        var all = branches.branches(tenantId).stream().map(BranchDirectory.BranchSummary::id).toList();
        return branchAccess.usable(tenantId, TenantContext.userId().orElse(null), all);
    }

    private void requireBranch(UUID tenantId, UUID branchId) {
        if (branchId == null || !mine(tenantId).contains(branchId)) {
            throw notFound();
        }
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(ErrorKind.NOT_FOUND, "SALES_DELIVERY_NOT_FOUND", "That delivery record was not found.");
    }
}
