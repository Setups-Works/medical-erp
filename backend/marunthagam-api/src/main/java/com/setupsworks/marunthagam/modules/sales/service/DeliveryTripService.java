package com.setupsworks.marunthagam.modules.sales.service;

import java.time.LocalDate;
import java.sql.Date;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;

/** Delivery planning (WHS-12): packed challans put on a route and vehicle for a day, with one pick list for the trip. */
@Service
public class DeliveryTripService {

    @Schema(name = "TripChallan")
    public record Challan(UUID id, String docNo, String customerName) {
    }

    @Schema(name = "TripPickLine")
    public record Pick(String itemName, String qty, String rack) {
    }

    @Schema(name = "DeliveryTrip")
    public record Trip(UUID id, LocalDate date, String routeName, String vehicleNo, String driver, String status, List<Challan> challans, List<Pick> pickList) {
    }

    @Schema(name = "DeliveryPlan")
    public record Plan(List<Trip> trips, List<Challan> waiting) {
    }

    @Schema(name = "DeliveryTripRequest")
    public record Input(UUID id, LocalDate date, UUID routeId, String vehicleNo, String driver, List<UUID> challanIds) {
    }

    private final JdbcTemplate jdbc;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;

    DeliveryTripService(JdbcTemplate jdbc, PermissionChecker permissions, AuditRecorder audit) {
        this.jdbc = jdbc;
        this.permissions = permissions;
        this.audit = audit;
    }

    private static MarunthagamException bad(String message) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_TRIP_INVALID", message);
    }

    @Transactional(readOnly = true)
    public Plan plan() {
        permissions.require(DeliveryChallanService.VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        List<Trip> trips = jdbc.query("""
                select t.id, t.trip_date, r.name, t.vehicle_no, t.driver, t.status from delivery_trip t
                  join sales_route r on r.id = t.route_id and r.tenant_id = t.tenant_id
                 where t.tenant_id = ? order by t.trip_date desc, t.created_at desc limit 50""", (rs, i) -> {
            UUID id = rs.getObject(1, UUID.class);
            return new Trip(id, rs.getDate(2).toLocalDate(), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6),
                    jdbc.query("""
                            select c.id, c.doc_no, p.name from delivery_trip_challan l
                              join delivery_challan c on c.id = l.challan_id and c.tenant_id = l.tenant_id
                              join party p on p.id = c.party_id and p.tenant_id = c.tenant_id
                             where l.tenant_id = ? and l.trip_id = ? order by c.doc_no""",
                            (c, n) -> new Challan(c.getObject(1, UUID.class), c.getString(2), c.getString(3)), tenantId, id),
                    jdbc.query("""
                            select i.name, sum(d.qty + d.free_qty), string_agg(distinct r.code, ', ') as rack from delivery_trip_challan l
                              join delivery_challan c on c.id = l.challan_id and c.tenant_id = l.tenant_id
                              join delivery_challan_line d on d.challan_id = l.challan_id and d.tenant_id = l.tenant_id
                              join item i on i.id = d.item_id and i.tenant_id = d.tenant_id
                              left join item_rack k on k.item_id = d.item_id and k.branch_id = c.branch_id and k.tenant_id = d.tenant_id
                              left join rack r on r.id = k.rack_id and r.tenant_id = k.tenant_id
                             where l.tenant_id = ? and l.trip_id = ? group by i.id, i.name order by rack nulls last, lower(i.name)""",
                            (p, n) -> new Pick(p.getString(1), p.getBigDecimal(2).stripTrailingZeros().toPlainString(), p.getString(3)), tenantId, id));
        }, tenantId);
        List<Challan> waiting = jdbc.query("""
                select c.id, c.doc_no, p.name from delivery_challan c join party p on p.id = c.party_id and p.tenant_id = c.tenant_id
                 where c.tenant_id = ? and c.status = 'PACKED'
                   and not exists (select 1 from delivery_trip_challan l where l.tenant_id = c.tenant_id and l.challan_id = c.id)
                 order by c.doc_date, c.doc_no limit 200""",
                (c, n) -> new Challan(c.getObject(1, UUID.class), c.getString(2), c.getString(3)), tenantId);
        return new Plan(trips, waiting);
    }

    /** Plans a trip. Only packed challans that are on no other trip are accepted; repeating the same id changes nothing. */
    @Transactional
    public Plan add(Input in) {
        permissions.require(DeliveryChallanService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        if (in.id() == null || in.date() == null || in.routeId() == null || in.vehicleNo() == null || in.vehicleNo().isBlank() || in.vehicleNo().trim().length() > 20
                || in.driver() == null || in.driver().isBlank() || in.driver().trim().length() > 100 || in.challanIds() == null || in.challanIds().isEmpty()
                || in.challanIds().size() > 100) {
            throw bad("Choose the date, route, vehicle, driver and at least one challan.");
        }
        if (jdbc.queryForObject("select count(*) from sales_route where tenant_id = ? and id = ?", Integer.class, tenantId, in.routeId()) == 0) {
            throw bad("We couldn’t find that route.");
        }
        UUID by = TenantContext.userId().orElse(null);
        int made = jdbc.update("insert into delivery_trip (id, tenant_id, trip_date, route_id, vehicle_no, driver, created_by, updated_by) values (?, ?, ?, ?, ?, ?, ?, ?) on conflict (id) do nothing",
                in.id(), tenantId, Date.valueOf(in.date()), in.routeId(), in.vehicleNo().trim(), in.driver().trim(), by, by);
        if (made == 1) {
            for (UUID challan : in.challanIds().stream().distinct().toList()) {
                int added = jdbc.update("""
                        insert into delivery_trip_challan (tenant_id, trip_id, challan_id, created_by, updated_by)
                        select c.tenant_id, ?, c.id, ?, ? from delivery_challan c where c.tenant_id = ? and c.id = ? and c.status = 'PACKED'
                        on conflict (tenant_id, challan_id) do nothing""", in.id(), by, by, tenantId, challan);
                if (added == 0) {
                    throw bad("A challan is no longer waiting. Refresh and choose again.");
                }
            }
            audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.DELIVERY_TRIP, in.id().toString(), "Planned a delivery trip"));
        }
        return plan();
    }

    /** Cancels a trip and frees its challans for another one. */
    @Transactional
    public Plan cancel(UUID id) {
        permissions.require(DeliveryChallanService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        int changed = jdbc.update("update delivery_trip set status = 'CANCELLED', updated_at = now(), updated_by = ?, version = version + 1 where tenant_id = ? and id = ? and status = 'PLANNED'",
                TenantContext.userId().orElse(null), tenantId, id);
        if (changed == 1) {
            jdbc.update("delete from delivery_trip_challan where tenant_id = ? and trip_id = ?", tenantId, id);
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.DELIVERY_TRIP, id.toString(), "Cancelled a delivery trip"));
        }
        return plan();
    }
}
