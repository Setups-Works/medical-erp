package com.setupsworks.marunthagam.modules.taxation.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.taxation.domain.TaxRules;
import com.setupsworks.marunthagam.modules.taxation.service.HsnGstLookupService;
import com.setupsworks.marunthagam.modules.taxation.service.HsnGstLookupService.HsnGstLookup;
import com.setupsworks.marunthagam.modules.taxation.service.HsnRateService;
import com.setupsworks.marunthagam.modules.taxation.service.HsnRateService.HsnRate;
import com.setupsworks.marunthagam.modules.taxation.service.HsnRateService.HsnRatePage;
import com.setupsworks.marunthagam.modules.taxation.service.HsnRateService.NewMapping;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** HSN to rate mapping (/gst/settings, GST-09). Permission is checked in the service; tenant from the token. */
@RestController
@RequestMapping(path = "/api/v1/hsn-rates", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "HSN rates", description = "Which of the business's tax rates applies to an HSN code, and from when.")
class HsnRateController {

    private final HsnRateService service;
    private final HsnGstLookupService lookup;

    HsnRateController(HsnRateService service, HsnGstLookupService lookup) {
        this.service = service;
        this.lookup = lookup;
    }

    @Operation(summary = "Fetch the GST of an HSN code", description = "From Marunthagam's list of pharmacy HSN rates (GST "
            + "Council, from 22-09-2025). An 8 or 6 digit code falls back to its heading. Also returns the business's "
            + "own rate for the code, if saved. Nothing is written.")
    @ApiResponse(responseCode = "200", description = "Suggestions, empty when the code isn't listed")
    @ApiResponse(responseCode = "400", description = "COMMON_VALIDATION_FAILED")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/lookup")
    HsnGstLookup lookupHsnGst(
            @RequestParam @Pattern(regexp = "^[0-9]{4}([0-9]{2}){0,2}$", message = TaxRules.HSN_MESSAGE) String hsn) {
        return lookup.lookup(hsn);
    }

    @Operation(summary = "HSN rates (page envelope)", description = "q = 2 to 8 digits, matched anywhere in the HSN "
            + "(codes that start with it first). active=true: in force today. Each item shows its rate and cess.")
    @ApiResponse(responseCode = "200", description = "One page of HSN rates")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    HsnRatePage listHsnRates(
            @RequestParam(required = false) @Pattern(regexp = "^[0-9]{2,8}$", message = "Enter at least 2 digits.") String q,
            @RequestParam(required = false) UUID taxRateId, @RequestParam(required = false) Boolean active,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return service.list(q, taxRateId, active, page, size);
    }

    @Operation(summary = "Map an HSN code to a tax rate", description = "HSN is 4, 6 or 8 digits. The rate must be one of "
            + "the business's own and the mapping must start inside its period. One HSN has one rate on any day.")
    @ApiResponse(responseCode = "201", description = "Added; ETag = its version")
    @ApiResponse(responseCode = "400", description = "Field errors (COMMON_VALIDATION_FAILED), TAX_HSN_INVALID, "
            + "TAX_PERIOD_INVALID, TAX_RATE_NOT_FOUND (rate unknown or another business's)")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "409", description = "TAX_HSN_OVERLAP, TAX_RATE_PERIOD_MISMATCH")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<HsnRate> createHsnRate(@Valid @RequestBody NewHsnRateRequest r) {
        HsnRate h = service.create(new NewMapping(r.hsn(), r.taxRateId(), r.validFrom(), r.validTo()));
        return ResponseEntity.status(HttpStatus.CREATED).header(HttpHeaders.ETAG, Versions.etag(h.version())).body(h);
    }

    @Operation(summary = "Set the end date of an HSN rate", description = "If-Match: its version. Only the end date can "
            + "change. Saving the same date keeps the version.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "Field errors (COMMON_VALIDATION_FAILED), TAX_PERIOD_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "TAX_HSN_RATE_NOT_FOUND (also another tenant's HSN rate)")
    @ApiResponse(responseCode = "409", description = "TAX_HSN_OVERLAP, COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<HsnRate> endHsnRate(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody HsnRateEndDateRequest r) {
        long version = Versions.fromIfMatch(ifMatch);
        HsnRate h = service.endDate(id, r.validTo(), version);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(h.version())).body(h);
    }

    /** Limits follow hsn_tax (V202612021100). The HSN is trimmed by the service. */
    record NewHsnRateRequest(
            @NotNull @Pattern(regexp = "\\s*" + "[0-9]{4}([0-9]{2}){0,2}" + "\\s*", message = TaxRules.HSN_MESSAGE) String hsn,
            @NotNull UUID taxRateId,
            @NotNull LocalDate validFrom,
            LocalDate validTo) {
    }

    record HsnRateEndDateRequest(@NotNull LocalDate validTo) {
    }
}
