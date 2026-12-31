package com.setupsworks.marunthagam.modules.party.web;

import com.setupsworks.marunthagam.modules.party.dto.response.GstinVerificationResponse;
import com.setupsworks.marunthagam.modules.party.service.GstinVerificationService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** GSTIN fetch for the supplier, customer and company forms (GSTIN_FETCH.md §5). */
@RestController
@RequestMapping(path = "/api/v1/gstin-verifications", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "GSTIN", description = "Verify a GSTIN and fetch its registration details.")
class GstinVerificationController {

    private static final String PROBLEM = "application/problem+json";

    private final GstinVerificationService service;

    GstinVerificationController(GstinVerificationService service) {
        this.service = service;
    }

    @Operation(summary = "Verify a GSTIN and fetch its details",
            description = "Format, state, PAN and check character are checked first; only a valid GSTIN is sent to "
                    + "the provider. If the provider is down, enter the details by hand: saving never depends on it.")
    @ApiResponse(responseCode = "200", description = "Details from the GST provider")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED",
            content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "404", description = "PARTY_GSTIN_NOT_FOUND",
            content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "422", description = "PARTY_GSTIN_INVALID (property failedCheck: FORMAT, STATE, PAN, "
            + "CHECK_CHARACTER)",
            content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "429", description = "PARTY_GSTIN_RATE_LIMITED",
            content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "503", description = "PARTY_GSTIN_SERVICE_UNAVAILABLE (also when no provider is set)",
            content = @Content(mediaType = PROBLEM, schema = @Schema(implementation = ProblemDetail.class)))
    @GetMapping("/{gstin}")
    @RequiresPermission({ "party.supplier.create", "party.customer.create", "tenancy.onboarding.manage" })
    GstinVerificationResponse verify(@PathVariable String gstin) {
        return service.fetch(gstin);
    }
}
