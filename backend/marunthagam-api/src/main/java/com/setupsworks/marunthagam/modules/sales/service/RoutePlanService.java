package com.setupsworks.marunthagam.modules.sales.service;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.sales.domain.DocumentMaster;
import com.setupsworks.marunthagam.modules.sales.domain.MasterKind;
import com.setupsworks.marunthagam.modules.sales.domain.RouteVisitDay;
import com.setupsworks.marunthagam.modules.sales.dto.request.RouteDaysRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.RoutePlanResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.RouteRetailerResponse;
import com.setupsworks.marunthagam.modules.sales.repository.CustomerSalesSetupRepository;
import com.setupsworks.marunthagam.modules.sales.repository.CustomerSalesSetupRepository.RouteCustomer;
import com.setupsworks.marunthagam.modules.sales.repository.DocumentMasterRepository;
import com.setupsworks.marunthagam.modules.sales.repository.RouteVisitDayRepository;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Routes and beats (WHS-11): the days a route is visited and the retailers on it. Routes themselves are a document master. */
@Service
public class RoutePlanService {

    private final DocumentMasterRepository masters;
    private final RouteVisitDayRepository visitDays;
    private final CustomerSalesSetupRepository setups;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    RoutePlanService(DocumentMasterRepository masters, RouteVisitDayRepository visitDays, CustomerSalesSetupRepository setups,
            PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.masters = masters;
        this.visitDays = visitDays;
        this.setups = setups;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    private static MarunthagamException bad(String message) {
        return new MarunthagamException(ErrorKind.INVALID, "SALES_ROUTE_INVALID", message);
    }

    @Transactional(readOnly = true)
    public List<RoutePlanResponse> list() {
        UUID tenantId = TenantContext.requireTenantId();
        Map<UUID, List<Integer>> days = visitDays.findByTenantIdOrderByWeekday(tenantId).stream().collect(
                Collectors.groupingBy(RouteVisitDay::getRouteId, Collectors.mapping(RouteVisitDay::getWeekday, Collectors.toList())));
        Map<UUID, List<RouteRetailerResponse>> retailers = setups.findRouteCustomers(tenantId).stream().collect(Collectors.groupingBy(
                RouteCustomer::getRouteId, Collectors.mapping(c -> new RouteRetailerResponse(c.getId(), c.getName()), Collectors.toList())));
        return masters.all(MasterKind.ROUTES, tenantId).stream().filter(DocumentMaster::isActive)
                .map(r -> new RoutePlanResponse(r.getId(), r.getName(), days.getOrDefault(r.getId(), List.of()),
                        retailers.getOrDefault(r.getId(), List.of())))
                .toList();
    }

    @Transactional
    public List<RoutePlanResponse> days(UUID routeId, RouteDaysRequest in) {
        permissions.require(DeliveryChallanService.VIEW); // the answer shows every route
        UUID tenantId = TenantContext.requireTenantId();
        requireRoute(tenantId, routeId);
        if (in.days() == null || in.days().stream().anyMatch(d -> d == null || d < 1 || d > 7)) {
            throw bad("Choose days from Monday to Sunday.");
        }
        visitDays.removeDays(tenantId, routeId);
        UUID by = TenantContext.userId().orElse(null);
        visitDays.saveAll(in.days().stream().distinct()
                .map(d -> new RouteVisitDay(tenantId, routeId, d, by, clock.instant())).toList());
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SALES_ROUTE, routeId.toString(), "Changed the visit days of a route"));
        return list();
    }

    /** Puts a customer on the route (moving them from any other), or takes them off it. */
    @Transactional
    public List<RoutePlanResponse> retailer(UUID routeId, UUID customerId, boolean on) {
        permissions.require(DeliveryChallanService.VIEW); // the answer shows every route
        UUID tenantId = TenantContext.requireTenantId();
        requireRoute(tenantId, routeId);
        if (!setups.customerExists(tenantId, customerId)) {
            throw bad("We couldn’t find that customer.");
        }
        UUID by = TenantContext.userId().orElse(null);
        if (on) {
            setups.putOnRoute(tenantId, customerId, routeId, by, clock.instant());
        } else {
            setups.takeOffRoute(tenantId, customerId, routeId, by, clock.instant());
        }
        audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SALES_ROUTE, routeId.toString(), on ? "Added a customer to a route" : "Removed a customer from a route"));
        return list();
    }

    private void requireRoute(UUID tenantId, UUID routeId) {
        if (!masters.exists(MasterKind.ROUTES, tenantId, routeId)) {
            throw new MarunthagamException(ErrorKind.NOT_FOUND, "SALES_ROUTE_NOT_FOUND", "We couldn’t find that route.");
        }
    }
}
