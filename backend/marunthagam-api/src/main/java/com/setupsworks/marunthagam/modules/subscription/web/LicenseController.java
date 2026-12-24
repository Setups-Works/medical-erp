package com.setupsworks.marunthagam.modules.subscription.web;

import java.net.URI;
import java.util.Locale;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.subscription.service.LicenseActivationService;
import com.setupsworks.marunthagam.modules.subscription.service.LicenseActivationService.LicenseState;
import com.setupsworks.marunthagam.modules.subscription.service.LicenseActivationService.RateLimited;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The business's license (LIC-03). Permissions are checked in the service; the business comes from the token only,
 * never from the body. The key travels in the body of one POST, never in a URL or header, and is not echoed back.
 */
@RestController
@RequestMapping(path = "/api/v1/license", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "License", description = "The business's license: activate the key Marunthagam sold you, and see the plan it gives.")
class LicenseController {

    /** {@code toString} hides the key so it never reaches a log line. */
    @Schema(name = "ActivateLicenseRequest")
    record ActivateLicenseRequest(@NotBlank(message = "Enter your license key.") String licenseKey) {
        @Override
        public String toString() {
            return "ActivateLicenseRequest[]";
        }
    }

    private final LicenseActivationService service;

    LicenseController(LicenseActivationService service) {
        this.service = service;
    }

    @Operation(operationId = "getLicenseState", summary = "The business's license and plan",
            description = "activated is true once a license key is bound to the business. The plan, dates and limits "
                    + "are the business's current plan snapshot, whether it came from a key or from Marunthagam staff.")
    @ApiResponse(responseCode = "200", description = "Current license; ETag = the plan snapshot's version")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    ResponseEntity<LicenseState> licenseState() {
        return etag(service.current());
    }

    @Operation(operationId = "activateLicenseKey", summary = "Activate a license key",
            description = "Owner only. The key is checked (check character included) and bound to the business in the "
                    + "token. Unknown, used, revoked, expired and mistyped keys all get the same 422 answer. At most "
                    + "5 attempts in 15 minutes per business (429 with Retry-After). Every attempt is recorded. "
                    + "Renewal or a second key is not available yet (409).")
    @ApiResponse(responseCode = "200", description = "Activated; the business's license and plan, ETag = its version")
    @ApiResponse(responseCode = "400", description = "COMMON_VALIDATION_FAILED (no key sent)")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "409", description = "SUBSCRIPTION_LICENSE_ALREADY_ACTIVE")
    @ApiResponse(responseCode = "422", description = "SUBSCRIPTION_LICENSE_INVALID (one answer for every key problem)")
    @ApiResponse(responseCode = "429", description = "SUBSCRIPTION_LICENSE_RATE_LIMITED, with Retry-After")
    @ApiResponse(responseCode = "503", description = "SUBSCRIPTION_LICENSE_NOT_CONFIGURED")
    @PostMapping(path = "/activate", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<LicenseState> activateLicenseKey(@Valid @RequestBody ActivateLicenseRequest r) {
        return etag(service.activate(r.licenseKey()));
    }

    /** Same Problem Details shape as everywhere, plus the Retry-After header the generic handler cannot set. */
    @ExceptionHandler(RateLimited.class)
    ResponseEntity<ProblemDetail> rateLimited(RateLimited ex) {
        ProblemDetail body = ProblemDetail.forStatusAndDetail(ex.status(), ex.getMessage());
        body.setType(URI.create("https://meno.app/problems/" + ex.code().toLowerCase(Locale.ROOT).replace('_', '-')));
        body.setTitle(HttpStatus.TOO_MANY_REQUESTS.getReasonPhrase());
        body.setProperty("code", ex.code());
        ex.properties().forEach(body::setProperty);
        return ResponseEntity.status(ex.status()).header(HttpHeaders.RETRY_AFTER, Long.toString(ex.retryAfterSeconds()))
                .body(body);
    }

    private static ResponseEntity<LicenseState> etag(LicenseState s) {
        ResponseEntity.BodyBuilder ok = ResponseEntity.ok();
        if (s.plan() != null) {
            ok.header(HttpHeaders.ETAG, Versions.etag(s.version()));
        }
        return ok.body(s);
    }
}
