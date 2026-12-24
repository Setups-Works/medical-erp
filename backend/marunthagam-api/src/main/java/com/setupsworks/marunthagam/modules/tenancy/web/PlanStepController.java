package com.setupsworks.marunthagam.modules.tenancy.web;

import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.subscription.api.PlanSelection.Catalogue;
import com.setupsworks.marunthagam.modules.tenancy.service.PlanStepService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * /subscription (PLT-14, onboarding Plan step): the business sees the plans on offer and starts a trial on one.
 * Thin: the tenant comes from the token only; permissions and every rule are checked in the services.
 */
@RestController
@RequestMapping(path = "/api/v1/subscription", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Subscription", description = "The business's own plan: plans on sale, usage against the limits and the free trial.")
class PlanStepController {

    @Schema(name = "SubscriptionTrialRequest")
    record TrialRequest(@NotNull(message = "Choose a plan.") UUID planId) {
    }

    private final PlanStepService service;

    PlanStepController(PlanStepService service) {
        this.service = service;
    }

    @Operation(summary = "The plan page: current plan, usage, trial rule and the plans on offer",
            description = "Needs subscription.plan.view. ETag = the subscription version (absent while the business has no plan).")
    @ApiResponse(responseCode = "200", description = "The catalogue")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    ResponseEntity<Catalogue> get() {
        return reply(service.get());
    }

    @Operation(summary = "Start a trial on a plan, or switch plan while on a trial",
            description = "Needs subscription.plan.manage. The plan must be on sale and match the business's edition (or be BOTH); "
                    + "a plan below what the business already uses is refused. The trial length is configuration. Switching keeps "
                    + "the trial dates. A business on a paid plan can't change it here. If-Match = the version, required once the "
                    + "business has a subscription. Marks the onboarding Plan step done.")
    @ApiResponse(responseCode = "200", description = "The catalogue after the change")
    @ApiResponse(responseCode = "400", description = "SUBSCRIPTION_PLAN_REQUIRED, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "SUBSCRIPTION_PLAN_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "SUBSCRIPTION_ALREADY_ACTIVE, SUBSCRIPTION_TRIAL_DISABLED, "
            + "SUBSCRIPTION_PLAN_NOT_ON_SALE, SUBSCRIPTION_USAGE_OVER_LIMIT, COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "422", description = "SUBSCRIPTION_EDITION_MISMATCH")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (a subscription exists and no If-Match)")
    @PostMapping(path = "/trial", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Catalogue> trial(@Valid @RequestBody TrialRequest r,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        return reply(service.chooseTrial(r.planId(), ifMatch == null ? null : Versions.fromIfMatch(ifMatch)));
    }

    private static ResponseEntity<Catalogue> reply(Catalogue c) {
        ResponseEntity.BodyBuilder ok = ResponseEntity.ok();
        if (c.current() != null) {
            ok.header(HttpHeaders.ETAG, Versions.etag(c.current().version()));
        }
        return ok.body(c);
    }
}
