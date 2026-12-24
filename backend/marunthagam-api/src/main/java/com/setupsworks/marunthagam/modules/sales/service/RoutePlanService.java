package com.setupsworks.marunthagam.modules.sales.service;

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

/** Routes and beats (WHS-11): the days a route is visited and the retailers on it. Routes themselves are a document master. */
@Service
public class RoutePlanService {

    @Schema(name = "RouteRetailer")
    public record Retailer(UUID id, String name) {
    }

    @Schema(name = "RoutePlan")
    public record Route(UUID id, String name, List<Integer> days, List<Retailer> retailers) {
    }

    @Schema(name = "RouteDaysRequest")
    public record DaysInput(List<Integer> days) {
    }

    private final JdbcTemplate jdbc;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;

    RoutePlanService(JdbcTemplate jdbc, PermissionChecker permissions, AuditRecorder audit) {
        this.jdbc = jdbc;
        this.permissions = permissions;
        this.audit = audit;
    }

    private static MarunthagamException bad(String message) {
        return new MarunthagamException(HttpStatus.BAD_REQUEST, "SALES_ROUTE_INVALID", message);
    }

    @Transactional(readOnly = true)
    public List<Route> list() {
        permissions.require(DeliveryChallanService.VIEW);
        UUID tenantId = TenantContext.requireTenantId();
        return jdbc.query("select id, name from sales_route where tenant_id = ? and is_active order by lower(name)", (rs, i) -> {
            UUID id = rs.getObject("id", UUID.class);
            return new Route(id, rs.getString("name"),
                    jdbc.queryForList("select weekday from route_visit_day where tenant_id = ? and route_id = ? order by weekday", Integer.class, tenantId, id),
                    jdbc.query("""
                            select p.id, p.name from customer_sales_setup c join party p on p.id = c.party_id and p.tenant_id = c.tenant_id
                             where c.tenant_id = ? and c.route_id = ? order by lower(p.name)""",
                            (r, n) -> new Retailer(r.getObject(1, UUID.class), r.getString(2)), tenantId, id));
        }, tenantId);
    }

    @Transactional
    public List<Route> days(UUID routeId, DaysInput in) {
        permissions.require(DeliveryChallanService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        requireRoute(tenantId, routeId);
        if (in.days() == null || in.days().stream().anyMatch(d -> d == null || d < 1 || d > 7)) {
            throw bad("Choose days from Monday to Sunday.");
        }
        jdbc.update("delete from route_visit_day where tenant_id = ? and route_id = ?", tenantId, routeId);
        UUID by = TenantContext.userId().orElse(null);
        in.days().stream().distinct().forEach(d -> jdbc.update(
                "insert into route_visit_day (tenant_id, route_id, weekday, created_by, updated_by) values (?, ?, ?, ?, ?)", tenantId, routeId, d, by, by));
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SALES_ROUTE, routeId.toString(), "Changed the visit days of a route"));
        return list();
    }

    /** Puts a customer on the route (moving them from any other), or takes them off it. */
    @Transactional
    public List<Route> retailer(UUID routeId, UUID customerId, boolean on) {
        permissions.require(DeliveryChallanService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        requireRoute(tenantId, routeId);
        if (jdbc.queryForObject("select count(*) from party where tenant_id = ? and id = ?", Integer.class, tenantId, customerId) == 0) {
            throw bad("We couldn’t find that customer.");
        }
        UUID by = TenantContext.userId().orElse(null);
        if (on) {
            jdbc.update("""
                    insert into customer_sales_setup (tenant_id, party_id, route_id, created_at, created_by, updated_at, updated_by)
                    values (?, ?, ?, now(), ?, now(), ?)
                    on conflict (tenant_id, party_id) do update set route_id = excluded.route_id, updated_at = now(), updated_by = excluded.updated_by,
                        version = customer_sales_setup.version + 1""", tenantId, customerId, routeId, by, by);
        } else {
            jdbc.update("update customer_sales_setup set route_id = null, updated_at = now(), updated_by = ?, version = version + 1 where tenant_id = ? and party_id = ? and route_id = ?",
                    by, tenantId, customerId, routeId);
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SALES_ROUTE, routeId.toString(), on ? "Added a customer to a route" : "Removed a customer from a route"));
        return list();
    }

    private void requireRoute(UUID tenantId, UUID routeId) {
        if (jdbc.queryForObject("select count(*) from sales_route where tenant_id = ? and id = ?", Integer.class, tenantId, routeId) == 0) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "SALES_ROUTE_NOT_FOUND", "We couldn’t find that route.");
        }
    }
}
