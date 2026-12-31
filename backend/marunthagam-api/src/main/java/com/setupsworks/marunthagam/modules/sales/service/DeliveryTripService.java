package com.setupsworks.marunthagam.modules.sales.service;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Paging;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.sales.domain.DeliveryTrip;
import com.setupsworks.marunthagam.modules.sales.domain.MasterKind;
import com.setupsworks.marunthagam.modules.sales.domain.SalesRoute;
import com.setupsworks.marunthagam.modules.sales.dto.request.DeliveryTripRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.DeliveryPlanResponse;
import com.setupsworks.marunthagam.modules.sales.mapper.WholesalePlanningMapper;
import com.setupsworks.marunthagam.modules.sales.repository.DeliveryTripRepository;
import com.setupsworks.marunthagam.modules.sales.repository.DeliveryTripRepository.PickLine;
import com.setupsworks.marunthagam.modules.sales.repository.DeliveryTripRepository.TripChallan;
import com.setupsworks.marunthagam.modules.sales.repository.DocumentMasterRepository;
import com.setupsworks.marunthagam.modules.sales.repository.SaleReferences;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Delivery planning (WHS-12): packed challans put on a route and vehicle for a day, with one pick list for the trip. */
@Service
public class DeliveryTripService {

    private static final int SHOWN = 50;

    private final DeliveryTripRepository trips;
    private final DocumentMasterRepository masters;
    private final SaleReferences references;
    private final WholesalePlanningMapper mapper;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final Clock clock;

    DeliveryTripService(DeliveryTripRepository trips, DocumentMasterRepository masters, SaleReferences references,
            WholesalePlanningMapper mapper, PermissionChecker permissions, AuditRecorder audit, Clock clock) {
        this.trips = trips;
        this.masters = masters;
        this.references = references;
        this.mapper = mapper;
        this.permissions = permissions;
        this.audit = audit;
        this.clock = clock;
    }

    private static MarunthagamException bad(String message) {
        return new MarunthagamException(ErrorKind.INVALID, "SALES_TRIP_INVALID", message);
    }

    @Transactional(readOnly = true)
    public DeliveryPlanResponse plan() {
        UUID tenantId = TenantContext.requireTenantId();
        List<DeliveryTrip> latest = trips.findLatest(tenantId, Paging.at(0, SHOWN));
        List<UUID> ids = latest.stream().map(DeliveryTrip::getId).toList();
        Map<UUID, List<TripChallan>> challans = ids.isEmpty() ? Map.of()
                : trips.findChallans(tenantId, ids).stream().collect(Collectors.groupingBy(TripChallan::getTripId));
        Map<UUID, List<PickLine>> picks = ids.isEmpty() ? Map.of()
                : trips.findPickLines(tenantId, ids).stream().collect(Collectors.groupingBy(PickLine::getTripId));
        return new DeliveryPlanResponse(
                latest.stream().map(t -> mapper.toTrip(t, challans.getOrDefault(t.getId(), List.of()),
                        picks.getOrDefault(t.getId(), List.of()))).toList(),
                mapper.toChallans(trips.findWaiting(tenantId)));
    }

    /** Plans a trip. Only packed challans that are on no other trip are accepted; repeating the same id changes nothing. */
    @Transactional
    public DeliveryPlanResponse add(DeliveryTripRequest in) {
        permissions.require(DeliveryChallanService.VIEW); // the answer shows every trip
        UUID tenantId = TenantContext.requireTenantId();
        if (in.id() == null || in.date() == null || in.routeId() == null || in.vehicleNo() == null || in.vehicleNo().isBlank() || in.vehicleNo().trim().length() > 20
                || in.driver() == null || in.driver().isBlank() || in.driver().trim().length() > 100 || in.challanIds() == null || in.challanIds().isEmpty()
                || in.challanIds().size() > 100) {
            throw bad("Choose the date, route, vehicle, driver and at least one challan.");
        }
        if (!masters.exists(MasterKind.ROUTES, tenantId, in.routeId())) {
            throw bad("We couldn’t find that route.");
        }
        UUID by = TenantContext.userId().orElse(null);
        trips.lockKey("trip:" + tenantId + ":" + in.id());
        if (!trips.existsByTenantIdAndId(tenantId, in.id())) {
            trips.saveAndFlush(new DeliveryTrip(in.id(), tenantId, in.date(), references.of(SalesRoute.class, in.routeId()),
                    in.vehicleNo().trim(), in.driver().trim(), by, clock.instant()));
            for (UUID challan : in.challanIds().stream().distinct().toList()) {
                if (trips.putChallan(tenantId, in.id(), challan, by) == 0) {
                    throw bad("A challan is no longer waiting. Refresh and choose again.");
                }
            }
            audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.DELIVERY_TRIP, in.id().toString(), "Planned a delivery trip"));
        }
        return plan();
    }

    /** Cancels a trip and frees its challans for another one. */
    @Transactional
    public DeliveryPlanResponse cancel(UUID id) {
        permissions.require(DeliveryChallanService.VIEW); // the answer shows every trip
        UUID tenantId = TenantContext.requireTenantId();
        DeliveryTrip trip = trips.findForUpdate(tenantId, id).orElse(null);
        if (trip != null && trip.getStatus() == DeliveryTrip.Status.PLANNED) {
            trip.cancel(TenantContext.userId().orElse(null), clock.instant());
            trips.flush();
            trips.freeChallans(tenantId, id);
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.DELIVERY_TRIP, id.toString(), "Cancelled a delivery trip"));
        }
        return plan();
    }
}
