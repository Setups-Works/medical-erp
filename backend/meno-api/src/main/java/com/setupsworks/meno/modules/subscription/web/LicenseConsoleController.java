package com.setupsworks.meno.modules.subscription.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.meno.common.web.Versions;
import com.setupsworks.meno.modules.subscription.service.LicenseConsoleService;
import com.setupsworks.meno.modules.subscription.service.LicenseConsoleService.Detail;
import com.setupsworks.meno.modules.subscription.service.LicenseConsoleService.Issue;
import com.setupsworks.meno.modules.subscription.service.LicenseConsoleService.Issued;
import com.setupsworks.meno.modules.subscription.service.LicenseConsoleService.LicencePage;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The license console (LIC-02, LIC-08). MENO staff only; platform.license.view / .manage are checked in the service. */
@RestController
@RequestMapping(path = "/api/v1/platform/licenses", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Platform licenses", description = "MENO staff only (ADR-0020): license keys sold.")
class LicenseConsoleController {

    record IssueLicenseRequest(@NotBlank(message = "Enter the buyer's name.") @Size(max = 200) String buyerName,
            @Size(max = 15) String buyerGstin, @NotBlank(message = "Enter the buyer's email address.") @Size(max = 254) String buyerEmail,
            @Size(max = 10) String buyerPhone, @NotNull(message = "Choose a plan.") UUID planId, LocalDate startsAt,
            LocalDate expiresAt, Boolean trial, @Min(1) @Max(1000000) Integer maxUsers,
            @Min(1) @Max(1000000) Integer maxBranches, @Min(1) @Max(1000000) Integer maxDevices,
            @Min(1) @Max(10000000) Integer maxInvoicesPerMonth, @Size(max = 500) String notes, Boolean sendEmail) {
    }

    record LicenseReasonRequest(@NotBlank(message = "Give a reason.") @Size(max = 300) String reason) {
    }

    record LicenseExtendRequest(@NotNull(message = "Pick the new end date.") LocalDate expiresAt,
            @NotBlank(message = "Give a reason.") @Size(max = 300) String reason) {
    }

    record LicensePlanRequest(@NotNull(message = "Choose a plan.") UUID planId,
            @NotBlank(message = "Give a reason.") @Size(max = 300) String reason) {
    }

    record LicenseTransferRequest(@NotNull(message = "Choose the business.") UUID tenantId,
            @NotBlank(message = "Give a reason.") @Size(max = 300) String reason) {
    }

    private final LicenseConsoleService service;

    LicenseConsoleController(LicenseConsoleService service) {
        this.service = service;
    }

    @Operation(summary = "License keys sold, newest first")
    @GetMapping
    LicencePage listLicenses(@RequestParam(required = false) @Pattern(regexp = "ISSUED|ACTIVE|SUSPENDED|REVOKED") String status,
            @RequestParam(required = false) UUID planId,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate expiringBefore,
            @RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(status, planId, expiringBefore, q, page, size);
    }

    @Operation(summary = "One license with its history and activations")
    @ApiResponse(responseCode = "200", description = "The license, its history and activations")
    @ApiResponse(responseCode = "404", description = "SUBSCRIPTION_LICENSE_NOT_FOUND")
    @GetMapping("/{id}")
    Detail getLicense(@PathVariable UUID id) {
        return service.get(id);
    }

    @Operation(summary = "Issue a license key",
            description = "The key is in this answer only. A repeat with the same Idempotency-Key answers without it.")
    @ApiResponse(responseCode = "201", description = "Issued")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Issued> issueLicense(@Valid @RequestBody IssueLicenseRequest r,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey) {
        Issued issued = service.issue(new Issue(r.buyerName(), r.buyerGstin(), r.buyerEmail(), r.buyerPhone(),
                r.planId(), r.startsAt(), r.expiresAt(), Boolean.TRUE.equals(r.trial()), r.maxUsers(),
                r.maxBranches(), r.maxDevices(), r.maxInvoicesPerMonth(), r.notes()), idempotencyKey);
        return ResponseEntity.status(HttpStatus.CREATED).header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(Boolean.TRUE.equals(r.sendEmail())
                        ? new Issued(issued.licence(), issued.key(), service.emailKey(issued.licence(), issued.key()))
                        : issued);
    }

    @Operation(summary = "Move the end date later", description = "If-Match: the license's version.")
    @PostMapping(path = "/{id}/extend", consumes = MediaType.APPLICATION_JSON_VALUE)
    Detail extendLicense(@PathVariable UUID id, @RequestHeader(HttpHeaders.IF_MATCH) String ifMatch,
            @Valid @RequestBody LicenseExtendRequest r) {
        return service.extend(id, Versions.fromIfMatch(ifMatch), r.expiresAt(), r.reason());
    }

    @Operation(summary = "Change the plan", description = "If-Match: the license's version.")
    @PostMapping(path = "/{id}/change-plan", consumes = MediaType.APPLICATION_JSON_VALUE)
    Detail changeLicensePlan(@PathVariable UUID id, @RequestHeader(HttpHeaders.IF_MATCH) String ifMatch,
            @Valid @RequestBody LicensePlanRequest r) {
        return service.changePlan(id, Versions.fromIfMatch(ifMatch), r.planId(), r.reason());
    }

    @Operation(summary = "Suspend an active license", description = "If-Match: the license's version.")
    @PostMapping(path = "/{id}/suspend", consumes = MediaType.APPLICATION_JSON_VALUE)
    Detail suspendLicense(@PathVariable UUID id, @RequestHeader(HttpHeaders.IF_MATCH) String ifMatch,
            @Valid @RequestBody LicenseReasonRequest r) {
        return service.suspend(id, Versions.fromIfMatch(ifMatch), r.reason());
    }

    @Operation(summary = "Resume a suspended license", description = "If-Match: the license's version.")
    @PostMapping(path = "/{id}/resume", consumes = MediaType.APPLICATION_JSON_VALUE)
    Detail resumeLicense(@PathVariable UUID id, @RequestHeader(HttpHeaders.IF_MATCH) String ifMatch,
            @Valid @RequestBody LicenseReasonRequest r) {
        return service.resume(id, Versions.fromIfMatch(ifMatch), r.reason());
    }

    @Operation(summary = "Revoke a license for good", description = "If-Match: the license's version.")
    @PostMapping(path = "/{id}/revoke", consumes = MediaType.APPLICATION_JSON_VALUE)
    Detail revokeLicense(@PathVariable UUID id, @RequestHeader(HttpHeaders.IF_MATCH) String ifMatch,
            @Valid @RequestBody LicenseReasonRequest r) {
        return service.revoke(id, Versions.fromIfMatch(ifMatch), r.reason());
    }

    @Operation(summary = "Replace the key", description = "If-Match: the license's version. The new key is shown once.")
    @PostMapping(path = "/{id}/reissue-key", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Issued> reissueLicenseKey(@PathVariable UUID id,
            @RequestHeader(HttpHeaders.IF_MATCH) String ifMatch, @Valid @RequestBody LicenseReasonRequest r) {
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(service.reissue(id, Versions.fromIfMatch(ifMatch), r.reason()));
    }

    @Operation(summary = "Move an activated license to another business", description = "If-Match: the license's version.")
    @PostMapping(path = "/{id}/transfer", consumes = MediaType.APPLICATION_JSON_VALUE)
    Detail transferLicense(@PathVariable UUID id, @RequestHeader(HttpHeaders.IF_MATCH) String ifMatch,
            @Valid @RequestBody LicenseTransferRequest r) {
        return service.transfer(id, Versions.fromIfMatch(ifMatch), r.tenantId(), r.reason());
    }
}
