package com.setupsworks.marunthagam.modules.subscription.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.subscription.service.SubscriptionAdminService;
import com.setupsworks.marunthagam.modules.subscription.service.SubscriptionAdminService.Assign;
import com.setupsworks.marunthagam.modules.subscription.service.SubscriptionAdminService.BusinessSubscription;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** A business's plan (PLT-14). Marunthagam staff only; platform.customer.view / .manage are checked in the service. */
@RestController
@RequestMapping(path = "/api/v1/platform/customers", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Platform subscriptions", description = "Marunthagam staff only (ADR-0020): the plan each business is on.")
class SubscriptionAdminController {

    record AssignRequest(@NotNull(message = "Choose a plan.") UUID planId, LocalDate startsOn, LocalDate endsOn,
            Boolean trial) {
    }

    private final SubscriptionAdminService service;

    SubscriptionAdminController(SubscriptionAdminService service) {
        this.service = service;
    }

    @Operation(summary = "A business's plan, limits and usage",
            description = "subscription is null while the business has no plan.")
    @ApiResponse(responseCode = "200", description = "Plan snapshot and current users and branches")
    @ApiResponse(responseCode = "404", description = "PLATFORM_TENANT_NOT_FOUND")
    @GetMapping("/{tenantId}/subscription")
    ResponseEntity<BusinessSubscription> get(@PathVariable UUID tenantId) {
        BusinessSubscription s = service.get(tenantId);
        return etag(s);
    }

    @Operation(summary = "Put a business on a plan, or move it to another",
            description = "If-Match: the subscription's version once it has one. The plan's limits are copied.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = its version")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, SUBSCRIPTION_PLAN_NOT_ON_SALE")
    @PutMapping(path = "/{tenantId}/subscription", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<BusinessSubscription> assign(@PathVariable UUID tenantId,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody AssignRequest r) {
        Long version = ifMatch == null || ifMatch.isBlank() ? null : Versions.fromIfMatch(ifMatch);
        return etag(service.assign(tenantId, new Assign(r.planId(), r.startsOn(), r.endsOn(), Boolean.TRUE.equals(r.trial())), version));
    }

    private static ResponseEntity<BusinessSubscription> etag(BusinessSubscription s) {
        ResponseEntity.BodyBuilder ok = ResponseEntity.ok();
        if (s.subscription() != null) {
            ok.header(HttpHeaders.ETAG, Versions.etag(s.subscription().version()));
        }
        return ok.body(s);
    }
}
