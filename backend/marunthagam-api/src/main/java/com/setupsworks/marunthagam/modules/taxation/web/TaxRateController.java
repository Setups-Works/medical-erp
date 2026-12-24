package com.setupsworks.marunthagam.modules.taxation.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.taxation.domain.TaxRules;
import com.setupsworks.marunthagam.modules.taxation.service.TaxRateService;
import com.setupsworks.marunthagam.modules.taxation.service.TaxRateService.NewRate;
import com.setupsworks.marunthagam.modules.taxation.service.TaxRateService.TaxRate;
import com.setupsworks.marunthagam.modules.taxation.service.TaxRateService.TaxRatePage;
import com.setupsworks.marunthagam.modules.taxation.service.TaxRateService.TaxRatePresets;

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

/** GST rate master (/gst/settings, GST-09). Permission is checked in the service; tenant from the token. */
@RestController
@RequestMapping(path = "/api/v1/tax-rates", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Tax rates", description = "The business's own GST rates (rate and cess percentages) with the dates they "
        + "apply. None is added for a business: it saves what applies.")
class TaxRateController {

    private final TaxRateService service;

    TaxRateController(TaxRateService service) {
        this.service = service;
    }

    @Operation(summary = "Tax rates (page envelope)", description = "Newest start date first. active=true: in force "
            + "today; active=false: ended or not started. Each has inUse = HSN rates that use it.")
    @ApiResponse(responseCode = "200", description = "One page of tax rates")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    TaxRatePage listRates(@RequestParam(required = false) Boolean active,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return service.list(active, page, size);
    }

    @Operation(summary = "Suggested GST rates", description = "Common pharmacy rates that fill the add form. The same "
            + "for every business; none applies until it is saved with POST.")
    @ApiResponse(responseCode = "200", description = "The presets, in display order")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/presets")
    TaxRatePresets listRatePresets() {
        return service.presets();
    }

    @Operation(summary = "Add a tax rate", description = "Percentages 0 to 100 with up to 2 decimals, as text. A saved "
            + "rate is never edited: add a new one and end the old one.")
    @ApiResponse(responseCode = "201", description = "Added; ETag = its version")
    @ApiResponse(responseCode = "400", description = "Field errors (COMMON_VALIDATION_FAILED), TAX_PERCENT_INVALID, "
            + "TAX_PERIOD_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "409", description = "TAX_RATE_DUPLICATE, TAX_RATE_OVERLAP")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<TaxRate> createRate(@Valid @RequestBody NewTaxRateRequest r) {
        TaxRate t = service.create(new NewRate(r.rate(), r.cess(), r.validFrom(), r.validTo()));
        return ResponseEntity.status(HttpStatus.CREATED).header(HttpHeaders.ETAG, Versions.etag(t.version())).body(t);
    }

    @Operation(summary = "Set the end date of a tax rate", description = "If-Match: its version. Only the end date can "
            + "change. Saving the same date keeps the version.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "Field errors (COMMON_VALIDATION_FAILED), TAX_PERIOD_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "TAX_RATE_NOT_FOUND (also another tenant's rate)")
    @ApiResponse(responseCode = "409", description = "TAX_RATE_OVERLAP, TAX_RATE_PERIOD_MISMATCH, COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<TaxRate> endRate(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody TaxRateEndDateRequest r) {
        long version = Versions.fromIfMatch(ifMatch);
        TaxRate t = service.endDate(id, r.validTo(), version);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(t.version())).body(t);
    }

    /** Limits follow tax_rate (V202612021100); cess is optional and means 0 when missing. */
    record NewTaxRateRequest(
            @NotNull @Pattern(regexp = TaxRules.PERCENT_PATTERN, message = TaxRules.PERCENT_MESSAGE) String rate,
            @Pattern(regexp = TaxRules.PERCENT_PATTERN, message = TaxRules.PERCENT_MESSAGE) String cess,
            @NotNull LocalDate validFrom,
            LocalDate validTo) {
    }

    record TaxRateEndDateRequest(@NotNull LocalDate validTo) {
    }
}
