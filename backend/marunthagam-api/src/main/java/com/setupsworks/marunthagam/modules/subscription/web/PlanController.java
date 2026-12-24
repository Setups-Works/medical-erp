package com.setupsworks.marunthagam.modules.subscription.web;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.subscription.service.PlanService;
import com.setupsworks.marunthagam.modules.subscription.service.PlanService.Plan;
import com.setupsworks.marunthagam.modules.subscription.service.PlanService.Plans;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** /platform/plans (LIC-01). Marunthagam staff only; platform.plan.manage is checked in the service. */
@RestController
@RequestMapping(path = "/api/v1/platform/plans", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Platform plans", description = "Marunthagam staff only (ADR-0020): the plan catalogue.")
class PlanController {

    record PlanRequest(@Size(max = 40) String code, @NotBlank(message = "Enter a name.") @Size(max = 100) String name,
            @NotBlank(message = "Choose an edition.") @Size(max = 10) String edition, Integer maxUsers,
            Integer maxBranches, Integer maxDevices, Integer maxInvoicesPerMonth,
            @Size(max = 30) List<@Size(max = 50) String> features, @NotNull Integer durationMonths,
            @NotNull Integer graceDays, @NotBlank(message = "Enter a price.") @Size(max = 20) String listPrice,
            @Size(max = 3) String currency, @NotNull Boolean active, @NotNull LocalDate validFrom, LocalDate validTo) {

        PlanService.PlanInput input() {
            return new PlanService.PlanInput(code, name, edition, maxUsers, maxBranches, maxDevices,
                    maxInvoicesPerMonth, features, durationMonths, graceDays, listPrice, currency, active, validFrom,
                    validTo);
        }
    }

    private final PlanService service;

    PlanController(PlanService service) {
        this.service = service;
    }

    @Operation(summary = "All plans")
    @ApiResponse(responseCode = "200", description = "Active first, then by code")
    @GetMapping
    Plans listPlans() {
        return service.list();
    }

    @Operation(summary = "Add a plan")
    @ApiResponse(responseCode = "201", description = "Added; ETag = its version")
    @ApiResponse(responseCode = "409", description = "SUBSCRIPTION_PLAN_EXISTS")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Plan> createPlan(@Valid @RequestBody PlanRequest r) {
        Plan plan = service.create(r.input());
        return ResponseEntity.status(HttpStatus.CREATED).header(HttpHeaders.ETAG, Versions.etag(plan.version()))
                .body(plan);
    }

    @Operation(summary = "Change a plan", description = "If-Match: its version. The code cannot change.")
    @ApiResponse(responseCode = "200", description = "Saved")
    @ApiResponse(responseCode = "404", description = "SUBSCRIPTION_PLAN_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Plan> updatePlan(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody PlanRequest r) {
        Plan plan = service.update(id, r.input(), Versions.fromIfMatch(ifMatch));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(plan.version())).body(plan);
    }
}
