package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.sales.dto.response.DeliveryBranchResponse;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import com.fasterxml.jackson.annotation.JsonFormat;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Home delivery (POS-18, DLV-01): orders, riders, status, cash on delivery and rider settlement. */
@Service
public class HomeDeliveryService {

    public static final String VIEW = "sales.delivery.view";
    public static final String MANAGE = "sales.delivery.manage";
    public static final String SETTLE = "sales.delivery.settle";

    /** Which states each state may move to. */
    private static final Map<String, Set<String>> NEXT = Map.of(
            "NEW", Set.of("ASSIGNED", "CANCELLED"),
            "ASSIGNED", Set.of("ASSIGNED", "OUT", "CANCELLED"),
            "OUT", Set.of("DELIVERED", "FAILED"),
            "FAILED", Set.of("ASSIGNED", "CANCELLED"));

    @Schema(name = "DeliveryRider")
    public record Rider(UUID id, String name, String phone, boolean active,
            @JsonFormat(shape = JsonFormat.Shape.STRING) @Schema(type = "string") BigDecimal cashHeld, String shiftName,
            Boolean onShift) {
    }

    @Schema(name = "DeliveryOrder")
    public record Order(UUID id, long number, String billNo, String customerName, String phone, String address,
            @JsonFormat(shape = JsonFormat.Shape.STRING) @Schema(type = "string") BigDecimal amount,
            boolean cashOnDelivery, String status, UUID riderId, String riderName, String note, Instant createdAt,
            boolean settled, String zoneName,
            @JsonFormat(shape = JsonFormat.Shape.STRING) @Schema(type = "string") BigDecimal deliveryCharge) {
    }

    /** {@code zoneName} null: no delivery area has this PIN code. */
    @Schema(name = "DeliveryQuote")
    public record Quote(String zoneName, @JsonFormat(shape = JsonFormat.Shape.STRING) @Schema(type = "string") BigDecimal charge,
            @JsonFormat(shape = JsonFormat.Shape.STRING) @Schema(type = "string") BigDecimal freeFrom) {
    }

    @Schema(name = "DeliveryBoard")
    public record Board(List<DeliveryBranchResponse> branches, List<Rider> riders, List<Order> orders) {
    }

    public record NewOrder(UUID branchId, String billNo, String customerName, String phone, String address,
            BigDecimal amount, boolean cashOnDelivery, String note, String pincode) {
    }

    private final NamedParameterJdbcTemplate jdbc;
    private final PermissionChecker permissions;
    private final BranchDirectory branches;
    private final BranchAccess branchAccess;
    private final AuditRecorder audit;
    private final Clock clock;

    HomeDeliveryService(NamedParameterJdbcTemplate jdbc, PermissionChecker permissions, BranchDirectory branches,
            BranchAccess branchAccess, AuditRecorder audit, Clock clock) {
        this.jdbc = jdbc;
        this.permissions = permissions;
        this.branches = branches;
        this.branchAccess = branchAccess;
        this.audit = audit;
        this.clock = clock;
    }

    /** With no branch chosen only the branch list comes back. */
    @Transactional(readOnly = true)
    public Board board(UUID branchId) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        Set<UUID> mine = mine(tenantId);
        List<DeliveryBranchResponse> choices = branches.branches(tenantId).stream().filter(b -> mine.contains(b.id()))
                .map(b -> new DeliveryBranchResponse(b.id(), b.name())).toList();
        if (branchId == null) {
            return new Board(choices, List.of(), List.of());
        }
        requireBranch(tenantId, branchId);
        var params = new MapSqlParameterSource("tenantId", tenantId).addValue("branch", branchId);
        List<Rider> riders = jdbc.query("""
                select r.*, s.name as shift_name, s.starts_at, s.ends_at, s.days, coalesce((select sum(o.amount) from delivery_order o
                         where o.tenant_id = r.tenant_id and o.rider_id = r.id and o.status = 'DELIVERED'
                           and o.cash_on_delivery and o.settlement_id is null), 0) as cash_held
                  from delivery_rider r
                  left join delivery_shift s on s.tenant_id = r.tenant_id and s.id = r.shift_id and s.is_active
                 where r.tenant_id = :tenantId and r.branch_id = :branch
                 order by r.is_active desc, r.name""", params,
                (rs, i) -> new Rider(rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("phone"),
                        rs.getBoolean("is_active"), rs.getBigDecimal("cash_held"), rs.getString("shift_name"),
                        ShiftClock.onShift(rs, clock)));
        List<Order> orders = jdbc.query("""
                select o.*, r.name as rider_name, z.name as zone_name
                  from delivery_order o
                  left join delivery_rider r on r.tenant_id = o.tenant_id and r.id = o.rider_id
                  left join delivery_zone z on z.tenant_id = o.tenant_id and z.id = o.zone_id
                 where o.tenant_id = :tenantId and o.branch_id = :branch
                 order by (o.status in ('DELIVERED', 'CANCELLED')), o.created_at desc
                 limit 200""", params,
                (rs, i) -> new Order(rs.getObject("id", UUID.class), rs.getLong("number"), rs.getString("bill_no"),
                        rs.getString("customer_name"), rs.getString("phone"), rs.getString("address"),
                        rs.getBigDecimal("amount"), rs.getBoolean("cash_on_delivery"), rs.getString("status"),
                        rs.getObject("rider_id", UUID.class), rs.getString("rider_name"), rs.getString("note"),
                        rs.getTimestamp("created_at").toInstant(), rs.getObject("settlement_id") != null, rs.getString("zone_name"),
                        rs.getBigDecimal("delivery_charge")));
        return new Board(choices, riders, orders);
    }

    @Transactional
    public void addRider(UUID branchId, String name, String phone) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        requireBranch(tenantId, branchId);
        var params = stamp(tenantId).addValue("id", Uuids.v7()).addValue("branch", branchId)
                .addValue("name", name.trim()).addValue("phone", phone);
        Integer same = jdbc.queryForObject("""
                select count(*) from delivery_rider
                 where tenant_id = :tenantId and branch_id = :branch and phone = :phone""", params, Integer.class);
        if (same != null && same > 0) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "SALES_DELIVERY_RIDER_EXISTS",
                    "A rider with this mobile number already exists.");
        }
        jdbc.update("""
                insert into delivery_rider (id, tenant_id, branch_id, name, phone, created_at, created_by, updated_at,
                    updated_by)
                values (:id, :tenantId, :branch, :name, :phone, :at, :by, :at, :by)""", params);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.DELIVERY_ORDER, params.getValue("id"),
                "Delivery rider added"));
    }

    @Transactional
    public void setRiderActive(UUID riderId, boolean active) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        requireBranch(tenantId, branchOf("delivery_rider", tenantId, riderId));
        jdbc.update("""
                update delivery_rider set is_active = :active, updated_at = :at, updated_by = :by,
                    version = version + 1 where tenant_id = :tenantId and id = :id""",
                stamp(tenantId).addValue("id", riderId).addValue("active", active));
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.DELIVERY_ORDER, riderId,
                "Delivery rider " + (active ? "switched on" : "switched off")));
    }

    /** A posted bill's number sets the amount; without one the typed amount is used. */
    @Transactional
    public void create(NewOrder order) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        requireBranch(tenantId, order.branchId());
        String billNo = order.billNo() == null || order.billNo().isBlank() ? null : order.billNo().trim();
        BigDecimal amount = order.amount();
        if (billNo != null) {
            amount = jdbc.query("""
                    select grand_total from sales_invoice
                     where tenant_id = :tenantId and branch_id = :branch and doc_no = :no and status = 'POSTED'
                     order by doc_date desc limit 1""",
                    new MapSqlParameterSource("tenantId", tenantId).addValue("branch", order.branchId())
                            .addValue("no", billNo),
                    (rs, i) -> rs.getBigDecimal(1)).stream().findFirst()
                    .orElseThrow(() -> new MarunthagamException(HttpStatus.NOT_FOUND, "SALES_DELIVERY_BILL_NOT_FOUND",
                            "No posted bill has that number in this branch."));
        }
        if (amount == null || amount.signum() < 0) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_DELIVERY_AMOUNT", "Enter the bill number or the amount.");
        }
        UUID id = Uuids.v7();
        ZoneCharge zone = order.pincode() == null || order.pincode().isBlank() ? null
                : zone(tenantId, order.branchId(), order.pincode()).orElse(null);
        jdbc.update("""
                insert into delivery_order (id, tenant_id, branch_id, bill_no, customer_name, phone, address, amount,
                    cash_on_delivery, note, pincode, zone_id, delivery_charge, created_at, created_by, updated_at, updated_by)
                values (:id, :tenantId, :branch, :bill, :name, :phone, :address, :amount, :cod, :note, :pincode, :zone, :charge,
                    :at, :by, :at, :by)""",
                stamp(tenantId).addValue("id", id).addValue("branch", order.branchId()).addValue("bill", billNo)
                        .addValue("name", order.customerName().trim()).addValue("phone", order.phone())
                        .addValue("address", order.address().trim()).addValue("amount", amount)
                        .addValue("cod", order.cashOnDelivery())
                        .addValue("note", order.note() == null || order.note().isBlank() ? null : order.note().trim())
                        .addValue("pincode", order.pincode() == null || order.pincode().isBlank() ? null : order.pincode())
                        .addValue("zone", zone == null ? null : zone.id(), java.sql.Types.OTHER)
                        .addValue("charge", zone == null ? null : zone.chargeFor(amount), java.sql.Types.NUMERIC));
        event(tenantId, id, "NEW", null);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.DELIVERY_ORDER, id, "Delivery order taken"));
    }

    @Transactional
    public void move(UUID orderId, String status, UUID riderId) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        var key = stamp(tenantId).addValue("id", orderId);
        var current = jdbc.query("""
                select branch_id, status, rider_id from delivery_order
                 where tenant_id = :tenantId and id = :id for update""", key,
                (rs, i) -> new Object[] { rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class) })
                .stream().findFirst().orElseThrow(HomeDeliveryService::notFound);
        UUID branchId = (UUID) current[0];
        requireBranch(tenantId, branchId);
        if (!NEXT.getOrDefault((String) current[1], Set.of()).contains(status)) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "SALES_DELIVERY_STATUS",
                    "This order cannot move to that status.");
        }
        UUID rider = (UUID) current[2];
        if ("ASSIGNED".equals(status)) {
            rider = riderId;
            Integer usable = jdbc.queryForObject("""
                    select count(*) from delivery_rider
                     where tenant_id = :tenantId and branch_id = :branch and id = :rider and is_active""",
                    new MapSqlParameterSource("tenantId", tenantId).addValue("branch", branchId)
                            .addValue("rider", riderId), Integer.class);
            if (riderId == null || usable == null || usable == 0) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_DELIVERY_RIDER", "Choose an active rider.");
            }
        }
        jdbc.update("""
                update delivery_order set status = :status, rider_id = :rider,
                    delivered_at = case when :status = 'DELIVERED' then cast(:at as timestamptz) end,
                    updated_at = :at, updated_by = :by, version = version + 1
                 where tenant_id = :tenantId and id = :id""",
                key.addValue("status", status).addValue("rider", rider, java.sql.Types.OTHER));
        event(tenantId, orderId, status, rider);
        if ("OUT".equals(current[1]) && rider != null) {
            // The trip is over: with no other order out, where the rider is stops being anyone's business (DLV-02).
            var riderKey = new MapSqlParameterSource("tenantId", tenantId).addValue("rider", rider);
            jdbc.queryForList("select id from delivery_rider where tenant_id = :tenantId and id = :rider for update", riderKey, UUID.class);
            jdbc.update("""
                    delete from delivery_rider_location where tenant_id = :tenantId and rider_id = :rider
                       and not exists (select 1 from delivery_order where tenant_id = :tenantId and rider_id = :rider and status = 'OUT')""",
                    riderKey);
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.DELIVERY_ORDER, orderId,
                "Delivery order marked " + status));
    }

    /**
     * The rider hands over all the cash they hold. {@code amount} must equal it, so a delivery made meanwhile is never
     * settled unseen. A repeated key does nothing.
     */
    @Transactional
    public void settle(UUID riderId, BigDecimal amount, UUID idempotencyKey) {
        permissions.require(SETTLE);
        UUID tenantId = TenantContext.requireTenantId();
        UUID branchId = branchOf("delivery_rider", tenantId, riderId);
        requireBranch(tenantId, branchId);
        var params = stamp(tenantId).addValue("rider", riderId).addValue("branch", branchId)
                .addValue("key", idempotencyKey);
        jdbc.queryForList("select id from delivery_rider where tenant_id = :tenantId and id = :rider for update", params,
                UUID.class);
        Integer done = jdbc.queryForObject("""
                select count(*) from delivery_settlement where tenant_id = :tenantId and idempotency_key = :key""",
                params, Integer.class);
        if (done != null && done > 0) {
            return;
        }
        String unsettled = """
                 where tenant_id = :tenantId and rider_id = :rider and status = 'DELIVERED' and cash_on_delivery
                   and settlement_id is null""";
        BigDecimal held = jdbc.queryForObject("select coalesce(sum(amount), 0) from delivery_order" + unsettled, params,
                BigDecimal.class);
        if (held == null || held.signum() <= 0 || held.compareTo(amount) != 0) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "SALES_DELIVERY_CASH_CHANGED",
                    "The cash this rider holds has changed. Check the figure and try again.");
        }
        UUID id = Uuids.v7();
        params.addValue("id", id).addValue("amount", held);
        jdbc.update("""
                insert into delivery_settlement (id, tenant_id, branch_id, rider_id, amount, idempotency_key,
                    created_at, created_by)
                values (:id, :tenantId, :branch, :rider, :amount, :key, :at, :by)""", params);
        jdbc.update("update delivery_order set settlement_id = :id, updated_at = :at, updated_by = :by" + unsettled,
                params);
        audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.DELIVERY_ORDER, id,
                "Rider cash settled: " + held.toPlainString()));
    }

    /** What delivery to a PIN code costs, for the person taking the order to put on the bill (DLV-03). */
    @Transactional(readOnly = true)
    public Quote quote(UUID branchId, String pincode, BigDecimal amount) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        requireBranch(tenantId, branchId);
        return zone(tenantId, branchId, pincode).map(z -> new Quote(z.name(), z.chargeFor(amount), z.freeFrom()))
                .orElse(new Quote(null, null, null));
    }

    private record ZoneCharge(UUID id, String name, BigDecimal charge, BigDecimal freeFrom) {

        BigDecimal chargeFor(BigDecimal amount) {
            return freeFrom != null && amount != null && amount.compareTo(freeFrom) >= 0 ? BigDecimal.ZERO : charge;
        }
    }

    private java.util.Optional<ZoneCharge> zone(UUID tenantId, UUID branchId, String pincode) {
        return jdbc.query("""
                select z.id, z.name, z.charge, z.free_from from delivery_zone_pincode p
                  join delivery_zone z on z.tenant_id = p.tenant_id and z.id = p.zone_id
                 where p.tenant_id = :tenantId and p.branch_id = :branch and p.pincode = :pincode and z.is_active""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("branch", branchId).addValue("pincode", pincode),
                (rs, i) -> new ZoneCharge(rs.getObject(1, UUID.class), rs.getString(2), rs.getBigDecimal(3),
                        rs.getBigDecimal(4))).stream().findFirst();
    }

    /** Every step is kept with its time and rider: a failed trip still counts after someone else delivers the order. */
    private void event(UUID tenantId, UUID orderId, String status, UUID riderId) {
        jdbc.update("""
                insert into delivery_order_event (id, tenant_id, order_id, status, rider_id, at, by_user)
                values (:id, :tenantId, :order, :status, :rider, :at, :by)""",
                stamp(tenantId).addValue("id", Uuids.v7()).addValue("order", orderId).addValue("status", status)
                        .addValue("rider", riderId, java.sql.Types.OTHER));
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

    /** {@code table} is a constant of this class, never input. */
    private UUID branchOf(String table, UUID tenantId, UUID id) {
        return jdbc.query("select branch_id from " + table + " where tenant_id = :tenantId and id = :id",
                new MapSqlParameterSource("tenantId", tenantId).addValue("id", id),
                (rs, i) -> rs.getObject(1, UUID.class)).stream().findFirst().orElseThrow(HomeDeliveryService::notFound);
    }

    private MapSqlParameterSource stamp(UUID tenantId) {
        return new MapSqlParameterSource("tenantId", tenantId).addValue("at", Timestamp.from(clock.instant()))
                .addValue("by", TenantContext.userId().orElse(null));
    }

    private static MarunthagamException notFound() {
        return new MarunthagamException(HttpStatus.NOT_FOUND, "SALES_DELIVERY_NOT_FOUND", "That delivery record was not found.");
    }
}
