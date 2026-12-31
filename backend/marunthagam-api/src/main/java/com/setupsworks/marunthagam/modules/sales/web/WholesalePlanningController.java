package com.setupsworks.marunthagam.modules.sales.web;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.dto.request.DeliveryTripRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.RouteDaysRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.SchemeClaimRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.SchemeSettleRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.DeliveryPlanResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.RoutePlanResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SchemeClaimPageResponse;
import com.setupsworks.marunthagam.modules.sales.service.DeliveryTripService;
import com.setupsworks.marunthagam.modules.sales.service.RoutePlanService;
import com.setupsworks.marunthagam.modules.sales.service.SchemeClaimService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Routes, delivery trips and scheme claims. The permission is checked here; the tenant comes from the token only. */
@RestController
@RequestMapping(path = "/api/v1/wholesale-planning", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("sales.challan.view")
@Tag(name = "Wholesale planning", description = "Routes and beats, delivery trips and scheme claims.")
class WholesalePlanningController {

    private final RoutePlanService routes;
    private final DeliveryTripService trips;
    private final SchemeClaimService claims;

    WholesalePlanningController(RoutePlanService routes, DeliveryTripService trips, SchemeClaimService claims) {
        this.routes = routes;
        this.trips = trips;
        this.claims = claims;
    }

    @Operation(operationId = "listRoutePlans", summary = "Routes with visit days and retailers")
    @GetMapping("/routes")
    List<RoutePlanResponse> routes() {
        return routes.list();
    }

    @Operation(operationId = "setRouteDays", summary = "Set a route's visit days")
    @RequiresPermission("sales.challan.manage")
    @PutMapping(path = "/routes/{id}/days", consumes = MediaType.APPLICATION_JSON_VALUE)
    List<RoutePlanResponse> days(@PathVariable UUID id, @RequestBody RouteDaysRequest in) {
        return routes.days(id, in);
    }

    @Operation(operationId = "addRouteRetailer", summary = "Put a customer on a route")
    @RequiresPermission("sales.challan.manage")
    @PutMapping("/routes/{id}/retailers/{customerId}")
    List<RoutePlanResponse> addRetailer(@PathVariable UUID id, @PathVariable UUID customerId) {
        return routes.retailer(id, customerId, true);
    }

    @Operation(operationId = "removeRouteRetailer", summary = "Take a customer off a route")
    @RequiresPermission("sales.challan.manage")
    @DeleteMapping("/routes/{id}/retailers/{customerId}")
    List<RoutePlanResponse> removeRetailer(@PathVariable UUID id, @PathVariable UUID customerId) {
        return routes.retailer(id, customerId, false);
    }

    @Operation(operationId = "getDeliveryPlan", summary = "Trips with pick lists, and challans waiting")
    @GetMapping("/trips")
    DeliveryPlanResponse plan() {
        return trips.plan();
    }

    @Operation(operationId = "addDeliveryTrip", summary = "Plan a delivery trip")
    @RequiresPermission("sales.challan.manage")
    @PostMapping(path = "/trips", consumes = MediaType.APPLICATION_JSON_VALUE)
    DeliveryPlanResponse addTrip(@RequestBody DeliveryTripRequest in) {
        return trips.add(in);
    }

    @Operation(operationId = "cancelDeliveryTrip", summary = "Cancel a trip and free its challans")
    @RequiresPermission("sales.challan.manage")
    @PostMapping("/trips/{id}/cancel")
    DeliveryPlanResponse cancelTrip(@PathVariable UUID id) {
        return trips.cancel(id);
    }

    @Operation(operationId = "getSchemeClaims", summary = "Free goods given in a period, and claims")
    @RequiresPermission("returns.claim.view")
    @GetMapping("/scheme-claims")
    SchemeClaimPageResponse claims(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return claims.page(from, to);
    }

    @Operation(operationId = "addSchemeClaim", summary = "Record a claim on a manufacturer")
    @RequiresPermission("returns.claim.manage")
    @PostMapping(path = "/scheme-claims", consumes = MediaType.APPLICATION_JSON_VALUE)
    SchemeClaimPageResponse addClaim(@RequestBody SchemeClaimRequest in) {
        return claims.add(in);
    }

    @Operation(operationId = "settleSchemeClaim", summary = "Record what the manufacturer gave")
    @RequiresPermission("returns.claim.manage")
    @PostMapping(path = "/scheme-claims/{id}/settle", consumes = MediaType.APPLICATION_JSON_VALUE)
    SchemeClaimPageResponse settle(@PathVariable UUID id, @RequestBody SchemeSettleRequest in) {
        return claims.settle(id, in);
    }
}
