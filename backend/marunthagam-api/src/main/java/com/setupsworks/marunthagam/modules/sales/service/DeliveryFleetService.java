package com.setupsworks.marunthagam.modules.sales.service;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Fleet (DLV-03, /delivery/fleet): riders with their vehicle and shift, vehicles, shifts, delivery areas with their charge, and
 * how each rider did. Nothing here is deleted, only switched off, so old orders keep their names.
 */
@Service
public class DeliveryFleetService {

    public static final String VIEW = "sales.fleet.view";
    public static final String MANAGE = "sales.fleet.manage";
    private static final ZoneId ZONE = ZoneId.of("Asia/Kolkata");
    private static final int MAX_DAYS = 366;

    @Schema(name = "FleetVehicleKind")
    public record VehicleKind(String code, String label) {
    }

    @Schema(name = "FleetVehicle")
    public record Vehicle(UUID id, String name, String kind, String registrationNo, LocalDate insuranceUntil,
            LocalDate pollutionUntil, boolean active, long version) {
    }

    /** {@code days}: 1 Monday to 7 Sunday. */
    @Schema(name = "FleetShift")
    public record Shift(UUID id, String name, @JsonFormat(pattern = "HH:mm") @Schema(type = "string", example = "09:00") LocalTime startsAt,
            @JsonFormat(pattern = "HH:mm") @Schema(type = "string", example = "18:00") LocalTime endsAt, List<Integer> days,
            boolean active, long version) {
    }

    @Schema(name = "FleetZone")
    public record Zone(UUID id, String name, List<String> pincodes,
            @JsonFormat(shape = JsonFormat.Shape.STRING) @Schema(type = "string") BigDecimal charge,
            @JsonFormat(shape = JsonFormat.Shape.STRING) @Schema(type = "string") BigDecimal freeFrom, boolean active,
            long version) {
    }

    /** {@code onShift} null: the rider has no shift. */
    @Schema(name = "FleetRider")
    public record FleetRider(UUID id, String name, String phone, UUID vehicleId, UUID shiftId, LocalDate licenceUntil,
            Boolean onShift, boolean active, long version) {
    }

    @Schema(name = "Fleet")
    public record Fleet(List<HomeDeliveryService.BranchChoice> branches, List<VehicleKind> vehicleKinds,
            List<FleetRider> riders, List<Vehicle> vehicles, List<Shift> shifts, List<Zone> zones, LocalDate today,
            boolean canManage) {
    }

    /** {@code averageMinutes}: from leaving to delivery; null when nothing was delivered. */
    @Schema(name = "RiderPerformance")
    public record Performance(UUID riderId, String name, long delivered, long failed, Long averageMinutes,
            @JsonFormat(shape = JsonFormat.Shape.STRING) @Schema(type = "string") BigDecimal cashCollected,
            @JsonFormat(shape = JsonFormat.Shape.STRING) @Schema(type = "string") BigDecimal cashHeld) {
    }

    public record VehicleInput(String name, String kind, String registrationNo, LocalDate insuranceUntil,
            LocalDate pollutionUntil, boolean active) {
    }

    public record ShiftInput(String name, LocalTime startsAt, LocalTime endsAt, List<Integer> days, boolean active) {
    }

    public record ZoneInput(String name, List<String> pincodes, BigDecimal charge, BigDecimal freeFrom, boolean active) {
    }

    public record RiderInput(String name, String phone, UUID vehicleId, UUID shiftId, LocalDate licenceUntil,
            boolean active) {
    }

    private final NamedParameterJdbcTemplate jdbc;
    private final PermissionChecker permissions;
    private final BranchDirectory branches;
    private final BranchAccess branchAccess;
    private final AuditRecorder audit;
    private final Clock clock;

    DeliveryFleetService(NamedParameterJdbcTemplate jdbc, PermissionChecker permissions, BranchDirectory branches,
            BranchAccess branchAccess, AuditRecorder audit, Clock clock) {
        this.jdbc = jdbc;
        this.permissions = permissions;
        this.branches = branches;
        this.branchAccess = branchAccess;
        this.audit = audit;
        this.clock = clock;
    }

    /** With no branch chosen only the branches and the kinds of vehicle come back. */
    @Transactional(readOnly = true)
    public Fleet fleet(UUID branchId) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        Set<UUID> mine = mine(tenantId);
        var choices = branches.branches(tenantId).stream().filter(b -> mine.contains(b.id()))
                .map(b -> new HomeDeliveryService.BranchChoice(b.id(), b.name())).toList();
        List<VehicleKind> kinds = jdbc.query("select code, label from delivery_vehicle_kind order by sort_order",
                (rs, i) -> new VehicleKind(rs.getString(1), rs.getString(2)));
        LocalDate today = LocalDate.now(clock.withZone(ZONE));
        boolean manage = permissions.has(MANAGE);
        if (branchId == null) {
            return new Fleet(choices, kinds, List.of(), List.of(), List.of(), List.of(), today, manage);
        }
        requireBranch(tenantId, branchId);
        var in = new MapSqlParameterSource("tenantId", tenantId).addValue("branch", branchId);
        String mineOnly = " where x.tenant_id = :tenantId and x.branch_id = :branch order by x.is_active desc, lower(x.name)";
        return new Fleet(choices, kinds,
                jdbc.query("select x.*, s.starts_at, s.ends_at, s.days from delivery_rider x left join delivery_shift s on s.tenant_id = x.tenant_id and s.id = x.shift_id and s.is_active" + mineOnly, in,
                        (rs, i) -> new FleetRider(rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("phone"),
                                rs.getObject("vehicle_id", UUID.class), rs.getObject("shift_id", UUID.class),
                                rs.getObject("licence_until", LocalDate.class), ShiftClock.onShift(rs, clock),
                                rs.getBoolean("is_active"), rs.getLong("version"))),
                jdbc.query("select x.* from delivery_vehicle x" + mineOnly, in,
                        (rs, i) -> new Vehicle(rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("kind"),
                                rs.getString("registration_no"), rs.getObject("insurance_until", LocalDate.class),
                                rs.getObject("pollution_until", LocalDate.class), rs.getBoolean("is_active"), rs.getLong("version"))),
                jdbc.query("select x.* from delivery_shift x" + mineOnly, in,
                        (rs, i) -> new Shift(rs.getObject("id", UUID.class), rs.getString("name"),
                                rs.getObject("starts_at", LocalTime.class), rs.getObject("ends_at", LocalTime.class),
                                Arrays.asList((Integer[]) rs.getArray("days").getArray()), rs.getBoolean("is_active"), rs.getLong("version"))),
                jdbc.query("select x.*, array(select p.pincode from delivery_zone_pincode p where p.tenant_id = x.tenant_id and p.zone_id = x.id order by p.pincode) as pincodes from delivery_zone x" + mineOnly, in,
                        (rs, i) -> new Zone(rs.getObject("id", UUID.class), rs.getString("name"),
                                Arrays.asList((String[]) rs.getArray("pincodes").getArray()), rs.getBigDecimal("charge"),
                                rs.getBigDecimal("free_from"), rs.getBoolean("is_active"), rs.getLong("version"))),
                today, manage);
    }

    /** What each rider did between two days. A trip that failed counts against the rider who made it. */
    @Transactional(readOnly = true)
    public List<Performance> performance(UUID branchId, LocalDate from, LocalDate to) {
        permissions.require(VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        requireBranch(tenantId, branchId);
        if (to.isBefore(from) || ChronoUnit.DAYS.between(from, to) >= MAX_DAYS) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_FLEET_PERIOD", "Choose up to one year, with the first day before the last.");
        }
        return jdbc.query("""
                with ended as (
                    select e.rider_id, e.order_id, e.status, e.at,
                           (select max(o.at) from delivery_order_event o where o.tenant_id = e.tenant_id and o.order_id = e.order_id
                               and o.rider_id = e.rider_id and o.status = 'OUT' and o.at <= e.at) as left_at
                      from delivery_order_event e
                     where e.tenant_id = :tenantId and e.status in ('DELIVERED', 'FAILED') and e.at >= :from and e.at < :until)
                select r.id, r.name, count(d.order_id) filter (where d.status = 'DELIVERED') as delivered,
                       count(d.order_id) filter (where d.status = 'FAILED') as failed,
                       round(avg(extract(epoch from d.at - d.left_at) / 60) filter (where d.status = 'DELIVERED')) as minutes,
                       coalesce(sum(o.amount) filter (where d.status = 'DELIVERED' and o.cash_on_delivery), 0) as collected,
                       coalesce((select sum(h.amount) from delivery_order h where h.tenant_id = r.tenant_id and h.rider_id = r.id
                           and h.status = 'DELIVERED' and h.cash_on_delivery and h.settlement_id is null), 0) as held
                  from delivery_rider r
                  left join ended d on d.rider_id = r.id
                  left join delivery_order o on o.tenant_id = r.tenant_id and o.id = d.order_id
                 where r.tenant_id = :tenantId and r.branch_id = :branch
                 group by r.tenant_id, r.id, r.name, r.is_active
                having r.is_active or count(d.order_id) > 0
                 order by delivered desc, lower(r.name)""",
                new MapSqlParameterSource("tenantId", tenantId).addValue("branch", branchId)
                        .addValue("from", Timestamp.from(from.atStartOfDay(ZONE).toInstant()))
                        .addValue("until", Timestamp.from(to.plusDays(1).atStartOfDay(ZONE).toInstant())),
                (rs, i) -> {
                    BigDecimal minutes = rs.getBigDecimal("minutes");
                    return new Performance(rs.getObject("id", UUID.class), rs.getString("name"), rs.getLong("delivered"),
                            rs.getLong("failed"), minutes == null ? null : minutes.longValue(), rs.getBigDecimal("collected"),
                            rs.getBigDecimal("held"));
                });
    }

    /** {@code id} null adds. */
    @Transactional
    public void saveVehicle(UUID id, UUID branchId, Long version, VehicleInput in) {
        Integer known = jdbc.queryForObject("select count(*) from delivery_vehicle_kind where code = :kind", Map.of("kind", in.kind()), Integer.class);
        if (known == null || known == 0) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_FLEET_KIND", "Choose the kind of vehicle from the list.");
        }
        String registration = in.registrationNo() == null ? "" : in.registrationNo().replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
        save("delivery_vehicle", "vehicle", id, branchId, version, in.name(), in.active(),
                "kind = :kind, registration_no = :registration, insurance_until = :insurance, pollution_until = :pollution",
                "kind, registration_no, insurance_until, pollution_until", ":kind, :registration, :insurance, :pollution",
                new MapSqlParameterSource("kind", in.kind()).addValue("registration", registration.isEmpty() ? null : registration)
                        .addValue("insurance", in.insuranceUntil(), Types.DATE).addValue("pollution", in.pollutionUntil(), Types.DATE),
                "A vehicle with this name or registration number already exists.");
    }

    @Transactional
    public void saveShift(UUID id, UUID branchId, Long version, ShiftInput in) {
        if (in.startsAt().equals(in.endsAt())) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_FLEET_SHIFT_TIMES", "The shift must end at another time than it starts.");
        }
        Integer[] days = in.days().stream().distinct().sorted().toArray(Integer[]::new);
        save("delivery_shift", "shift", id, branchId, version, in.name(), in.active(),
                "starts_at = :starts, ends_at = :ends, days = cast(:days as integer[])", "starts_at, ends_at, days",
                ":starts, :ends, cast(:days as integer[])",
                new MapSqlParameterSource().addValue("starts", in.startsAt(), Types.TIME).addValue("ends", in.endsAt(), Types.TIME)
                        .addValue("days", "{" + String.join(",", Arrays.stream(days).map(String::valueOf).toList()) + "}"),
                "A shift with this name already exists.");
    }

    @Transactional
    public void saveZone(UUID id, UUID branchId, Long version, ZoneInput in) {
        List<String> pincodes = in.pincodes().stream().distinct().toList();
        UUID zone = save("delivery_zone", "delivery area", id, branchId, version, in.name(), in.active(),
                "charge = :charge, free_from = :free", "charge, free_from", ":charge, :free",
                new MapSqlParameterSource("charge", in.charge()).addValue("free", in.freeFrom(), Types.NUMERIC),
                "A delivery area with this name already exists.");
        UUID tenantId = TenantContext.requireTenantId();
        var key = new MapSqlParameterSource("tenantId", tenantId).addValue("zone", zone);
        jdbc.update("delete from delivery_zone_pincode where tenant_id = :tenantId and zone_id = :zone", key);
        for (String pincode : pincodes) {
            int added = jdbc.update("""
                    insert into delivery_zone_pincode (tenant_id, branch_id, pincode, zone_id)
                    select tenant_id, branch_id, :pincode, id from delivery_zone where tenant_id = :tenantId and id = :zone
                    on conflict (tenant_id, branch_id, pincode) do nothing""", key.addValue("pincode", pincode));
            if (added == 0) {
                throw new MarunthagamException(HttpStatus.CONFLICT, "SALES_FLEET_PINCODE_TAKEN",
                        "PIN code " + pincode + " already belongs to another delivery area.");
            }
        }
    }

    @Transactional
    public void saveRider(UUID id, UUID branchId, Long version, RiderInput in) {
        UUID branch = id == null ? branchId : branchOf("delivery_rider", id);
        belongs("delivery_vehicle", in.vehicleId(), branch, "SALES_FLEET_VEHICLE", "Choose a vehicle of this branch.");
        belongs("delivery_shift", in.shiftId(), branch, "SALES_FLEET_SHIFT", "Choose a shift of this branch.");
        save("delivery_rider", "rider", id, branchId, version, in.name(), in.active(),
                "phone = :phone, vehicle_id = :vehicle, shift_id = :shift, licence_until = :licence",
                "phone, vehicle_id, shift_id, licence_until", ":phone, :vehicle, :shift, :licence",
                new MapSqlParameterSource("phone", in.phone()).addValue("vehicle", in.vehicleId(), Types.OTHER)
                        .addValue("shift", in.shiftId(), Types.OTHER).addValue("licence", in.licenceUntil(), Types.DATE),
                "A rider with this mobile number already exists.");
    }

    // ---------------------------------------------------------------- helpers

    /** Table, column and value lists are constants of this class, never input. */
    private UUID save(String table, String word, UUID id, UUID branchId, Long version, String name, boolean active,
            String set, String columns, String values, MapSqlParameterSource params, String taken) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        requireBranch(tenantId, id == null ? branchId : branchOf(table, id));
        UUID target = id == null ? Uuids.v7() : id;
        params.addValue("tenantId", tenantId).addValue("id", target).addValue("branch", branchId, Types.OTHER)
                .addValue("name", name.trim()).addValue("active", active).addValue("version", version, Types.BIGINT)
                .addValue("at", Timestamp.from(clock.instant())).addValue("by", TenantContext.userId().orElse(null), Types.OTHER);
        try {
            if (id == null) {
                jdbc.update("insert into " + table + " (id, tenant_id, branch_id, name, is_active, " + columns
                        + ", created_at, created_by, updated_at, updated_by) values (:id, :tenantId, :branch, :name, :active, " + values
                        + ", :at, :by, :at, :by)", params);
            } else if (jdbc.update("update " + table + " set name = :name, is_active = :active, " + set
                    + ", updated_at = :at, updated_by = :by, version = version + 1 where tenant_id = :tenantId and id = :id and version = :version", params) == 0) {
                throw new MarunthagamException(HttpStatus.CONFLICT, "COMMON_VERSION_CONFLICT",
                        "Someone else changed this just now. Reload to see the latest and try again.");
            }
        } catch (DuplicateKeyException e) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "SALES_FLEET_TAKEN", taken);
        }
        audit.record(AuditEvent.of(id == null ? AuditAction.CREATE : AuditAction.UPDATE, AuditEntity.DELIVERY_ORDER, target,
                (id == null ? "Added the " : "Changed the ") + word + " " + name.trim()));
        return target;
    }

    private void belongs(String table, UUID id, UUID branchId, String code, String message) {
        if (id != null) {
            Integer n = jdbc.queryForObject("select count(*) from " + table + " where tenant_id = :tenantId and branch_id = :branch and id = :id",
                    new MapSqlParameterSource("tenantId", TenantContext.requireTenantId()).addValue("branch", branchId).addValue("id", id), Integer.class);
            if (n == null || n == 0) {
                throw new MarunthagamException(HttpStatus.BAD_REQUEST, code, message);
            }
        }
    }

    private UUID branchOf(String table, UUID id) {
        return jdbc.query("select branch_id from " + table + " where tenant_id = :tenantId and id = :id",
                new MapSqlParameterSource("tenantId", TenantContext.requireTenantId()).addValue("id", id),
                (rs, i) -> rs.getObject(1, UUID.class)).stream().findFirst().orElseThrow(DeliveryFleetService::notFound);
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
        return new MarunthagamException(HttpStatus.NOT_FOUND, "SALES_FLEET_NOT_FOUND", "That fleet record was not found.");
    }
}
