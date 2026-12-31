package com.setupsworks.marunthagam.modules.compliance.web;

import java.net.URI;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.compliance.dto.request.EndCeilingRequest;
import com.setupsworks.marunthagam.modules.compliance.dto.request.NewCeilingPriceRequest;
import com.setupsworks.marunthagam.modules.compliance.dto.response.CeilingCheckResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.CeilingEntryPageResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.CeilingEntryResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.CeilingMrpCheckPageResponse;
import com.setupsworks.marunthagam.modules.compliance.dto.response.CeilingOptionsResponse;
import com.setupsworks.marunthagam.modules.compliance.service.CeilingPriceService;
import com.setupsworks.marunthagam.modules.compliance.service.CeilingPriceService.CeilingCreated;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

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

/**
 * NPPA / DPCO ceiling prices (/compliance/ceiling-prices, CMP-12). The pharmacy records them from NPPA notifications;
 * Marunthagam supplies none and the check is advisory. Permission checked here; tenant from the token.
 */
@RestController
@RequestMapping(path = "/api/v1/compliance/ceiling-prices", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("compliance.ceiling.view")
@Tag(name = "Ceiling prices", description = "NPPA / DPCO ceiling prices the pharmacy records, and the advisory MRP check.")
class CeilingPriceController {

    private final CeilingPriceService service;

    CeilingPriceController(CeilingPriceService service) {
        this.service = service;
    }

    @Operation(summary = "Ceiling prices (page envelope)", description = "q (2+ characters) finds medicine names and "
            + "notification numbers containing it; active = true is in force today, false is ended or not started; "
            + "itemId narrows to one medicine. The summary counts all entries.")
    @ApiResponse(responseCode = "200", description = "One page of ceiling prices")
    @ApiResponse(responseCode = "400", description = "COMPLIANCE_CEILING_SEARCH_TOO_SHORT, COMMON_VALIDATION_FAILED")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    CeilingEntryPageResponse listCeilingPrices(@RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) Boolean active, @RequestParam(required = false) UUID itemId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(200) int size) {
        return service.list(q, active, itemId, page, size);
    }

    @Operation(summary = "CeilingLimits for the ceiling price form", description = "The mode (always ADVISORY) and the limits "
            + "the form needs, from configuration.")
    @ApiResponse(responseCode = "200", description = "The options")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/options")
    CeilingOptionsResponse getCeilingPriceOptions() {
        return service.options();
    }

    @Operation(summary = "The ceiling price in force for a medicine on a date",
            description = "date defaults to today. entry is null when the medicine has none. Billing and purchase "
                    + "will call this later; today nothing blocks on it (advisory).")
    @ApiResponse(responseCode = "200", description = "The entry in force, or entry = null")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/check")
    CeilingCheckResponse checkCeilingPrice(@RequestParam @NotNull UUID itemId, @RequestParam(required = false) LocalDate date) {
        return service.check(itemId, date);
    }

    @Operation(summary = "MRP check results", description = "Batches in stock of medicines whose ceiling is in force "
            + "today: MRP, MRP without GST (MRP / (1 + GST rate / 100), 4 decimals, half-up), the ceiling, the "
            + "excess and the result OVER, WITHIN or NO_RATE (no GST rate on the day: nothing is guessed). "
            + "branchId and status narrow the list; the summary counts the branch filter before the status filter. "
            + "Advisory only.")
    @ApiResponse(responseCode = "200", description = "One page of batch results")
    @ApiResponse(responseCode = "400", description = "COMMON_VALIDATION_FAILED (unknown status)")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/mrp-check")
    CeilingMrpCheckPageResponse getMrpCheck(@RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(200) int size) {
        return service.mrpCheck(branchId, status, page, size);
    }

    @Operation(summary = "Record a ceiling price", description = "Copied by the pharmacy from an NPPA notification "
            + "(number and date required). Price is decimal text (or a JSON number) per the medicine's pack, excluding GST, up to 4 decimals. The "
            + "entry is open-ended until it is ended; a medicine can't have two for the same days. Send an "
            + "Idempotency-Key (UUID): repeating the request returns the same entry (200, Idempotent-Replayed: true).")
    @ApiResponse(responseCode = "201", description = "Recorded; Location and ETag set")
    @ApiResponse(responseCode = "200", description = "Replay of an earlier create with the same Idempotency-Key")
    @ApiResponse(responseCode = "400", description = "Field errors (COMMON_VALIDATION_FAILED)")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "COMPLIANCE_CEILING_ITEM_NOT_FOUND (also another business's)")
    @ApiResponse(responseCode = "409", description = "COMPLIANCE_CEILING_OVERLAP")
    @ApiResponse(responseCode = "422", description = "COMPLIANCE_CEILING_PRICE_INVALID, COMPLIANCE_CEILING_DATE_INVALID, "
            + "COMMON_IDEMPOTENCY_MISMATCH")
    @RequiresPermission("compliance.ceiling.manage")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<CeilingEntryResponse> createCeilingPrice(@Valid @RequestBody NewCeilingPriceRequest request,
            @Parameter(description = "Client-generated UUID; repeat it when retrying the same request")
            @RequestHeader(name = "Idempotency-Key", required = false) UUID idempotencyKey) {
        CeilingCreated created = service.create(request, idempotencyKey);
        CeilingEntryResponse e = created.entry();
        ResponseEntity.BodyBuilder res = created.replayed() ? ResponseEntity.ok().header("Idempotent-Replayed", "true")
                : ResponseEntity.status(HttpStatus.CREATED);
        return res.location(URI.create("/api/v1/compliance/ceiling-prices/" + e.id()))
                .header(HttpHeaders.ETAG, Versions.etag(e.version())).body(e);
    }

    @Operation(summary = "End a ceiling price", description = "If-Match: its version. Sets the last day it applies "
            + "(not before its start). The only change a saved entry allows; it is never edited or deleted.")
    @ApiResponse(responseCode = "200", description = "Ended; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "Field errors (COMMON_VALIDATION_FAILED)")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "COMPLIANCE_CEILING_NOT_FOUND (also another business's)")
    @ApiResponse(responseCode = "409", description = "COMPLIANCE_CEILING_ALREADY_ENDED, COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "422", description = "COMPLIANCE_CEILING_END_DATE_INVALID")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @RequiresPermission("compliance.ceiling.manage")
    @PostMapping(path = "/{id}/end", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<CeilingEntryResponse> endCeilingPrice(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody EndCeilingRequest request) {
        CeilingEntryResponse e = service.end(id, request, Versions.fromIfMatch(ifMatch));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(e.version())).body(e);
    }
}
