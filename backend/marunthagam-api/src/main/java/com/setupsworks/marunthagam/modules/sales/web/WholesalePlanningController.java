package com.setupsworks.marunthagam.modules.sales.web;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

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

import com.setupsworks.marunthagam.modules.sales.service.DeliveryTripService;
import com.setupsworks.marunthagam.modules.sales.service.RoutePlanService;
import com.setupsworks.marunthagam.modules.sales.service.SchemeClaimService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

/** Routes, delivery trips and scheme claims. Permissions are checked in the services; the tenant comes from the token only. */
@RestController
@RequestMapping(path = "/api/v1/wholesale-planning", produces = MediaType.APPLICATION_JSON_VALUE)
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
    List<RoutePlanService.Route> routes() {
        return routes.list();
    }

    @Operation(operationId = "setRouteDays", summary = "Set a route's visit days")
    @PutMapping(path = "/routes/{id}/days", consumes = MediaType.APPLICATION_JSON_VALUE)
    List<RoutePlanService.Route> days(@PathVariable UUID id, @RequestBody RoutePlanService.DaysInput in) {
        return routes.days(id, in);
    }

    @Operation(operationId = "addRouteRetailer", summary = "Put a customer on a route")
    @PutMapping("/routes/{id}/retailers/{customerId}")
    List<RoutePlanService.Route> addRetailer(@PathVariable UUID id, @PathVariable UUID customerId) {
        return routes.retailer(id, customerId, true);
    }

    @Operation(operationId = "removeRouteRetailer", summary = "Take a customer off a route")
    @DeleteMapping("/routes/{id}/retailers/{customerId}")
    List<RoutePlanService.Route> removeRetailer(@PathVariable UUID id, @PathVariable UUID customerId) {
        return routes.retailer(id, customerId, false);
    }

    @Operation(operationId = "getDeliveryPlan", summary = "Trips with pick lists, and challans waiting")
    @GetMapping("/trips")
    DeliveryTripService.Plan plan() {
        return trips.plan();
    }

    @Operation(operationId = "addDeliveryTrip", summary = "Plan a delivery trip")
    @PostMapping(path = "/trips", consumes = MediaType.APPLICATION_JSON_VALUE)
    DeliveryTripService.Plan addTrip(@RequestBody DeliveryTripService.Input in) {
        return trips.add(in);
    }

    @Operation(operationId = "cancelDeliveryTrip", summary = "Cancel a trip and free its challans")
    @PostMapping("/trips/{id}/cancel")
    DeliveryTripService.Plan cancelTrip(@PathVariable UUID id) {
        return trips.cancel(id);
    }

    @Operation(operationId = "getSchemeClaims", summary = "Free goods given in a period, and claims")
    @GetMapping("/scheme-claims")
    SchemeClaimService.Page claims(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return claims.page(from, to);
    }

    @Operation(operationId = "addSchemeClaim", summary = "Record a claim on a manufacturer")
    @PostMapping(path = "/scheme-claims", consumes = MediaType.APPLICATION_JSON_VALUE)
    SchemeClaimService.Page addClaim(@RequestBody SchemeClaimService.Input in) {
        return claims.add(in);
    }

    @Operation(operationId = "settleSchemeClaim", summary = "Record what the manufacturer gave")
    @PostMapping(path = "/scheme-claims/{id}/settle", consumes = MediaType.APPLICATION_JSON_VALUE)
    SchemeClaimService.Page settle(@PathVariable UUID id, @RequestBody SchemeClaimService.Settle in) {
        return claims.settle(id, in);
    }
}
