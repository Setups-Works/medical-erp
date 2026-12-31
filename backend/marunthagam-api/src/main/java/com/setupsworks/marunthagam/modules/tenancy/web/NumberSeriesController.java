package com.setupsworks.marunthagam.modules.tenancy.web;

import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.tenancy.service.NumberSeriesService;
import com.setupsworks.marunthagam.modules.tenancy.service.NumberSeriesService.NewSeries;
import com.setupsworks.marunthagam.modules.tenancy.service.NumberSeriesService.NumberSeries;
import com.setupsworks.marunthagam.modules.tenancy.service.NumberSeriesService.NumberSeriesOptions;
import com.setupsworks.marunthagam.modules.tenancy.service.NumberSeriesService.NumberSeriesPage;
import com.setupsworks.marunthagam.modules.tenancy.service.NumberSeriesService.SeriesChange;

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

/** Document number series (/admin/number-series, PLT-05). Permission is checked in the service; tenant from the token. */
@RestController
@RequestMapping(path = "/api/v1/number-series", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Number series", description = "Prefix, digits and next number of each document type, per branch and "
        + "financial year (GST Rule 46: at most 16 characters).")
class NumberSeriesController {

    /** Letters, digits, hyphen and slash only (GST Rule 46); spaces around it are trimmed, stored upper-case. */
    private static final String PREFIX = "\\s*[A-Za-z0-9/-]{1,10}\\s*";
    private static final String PREFIX_MESSAGE = "Use up to 10 letters, digits, hyphens or slashes.";
    private static final String DOC_TYPE = "\\s*[A-Za-z0-9_]{1,20}\\s*";

    private final NumberSeriesService service;

    NumberSeriesController(NumberSeriesService service) {
        this.service = service;
    }

    @Operation(summary = "Number series (page envelope)", description = "Newest financial year first. Each item has "
            + "the next number as it will print (preview).")
    @ApiResponse(responseCode = "200", description = "One page of series")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    NumberSeriesPage listSeries(@RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @Size(max = 20) String docType,
            @RequestParam(required = false) UUID fyId, @RequestParam(required = false) Boolean active,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return service.list(branchId, docType, fyId, active, page, size);
    }

    @Operation(summary = "Choices for the series form", description = "The tenant's branches and financial years, the "
            + "document types, and the character limit.")
    @ApiResponse(responseCode = "200", description = "Branches, financial years, document types")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/options")
    NumberSeriesOptions seriesOptions() {
        return service.options();
    }

    @Operation(summary = "Add a number series", description = "One series per branch, document type and financial "
            + "year; the prefix is stored upper-case and is unique among the tenant's series in that year.")
    @ApiResponse(responseCode = "201", description = "Added; ETag = its version")
    @ApiResponse(responseCode = "400", description = "Field errors (COMMON_VALIDATION_FAILED), "
            + "TENANCY_BRANCH_NOT_FOUND, TENANCY_FY_NOT_FOUND, TENANCY_DOC_TYPE_UNKNOWN, "
            + "TENANCY_NUMBER_SERIES_TOO_LONG, TENANCY_NUMBER_SERIES_VALUE_TOO_LARGE")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "409", description = "TENANCY_NUMBER_SERIES_EXISTS, "
            + "TENANCY_NUMBER_SERIES_PREFIX_TAKEN")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<NumberSeries> createSeries(@Valid @RequestBody NewNumberSeriesRequest r) {
        NumberSeries s = service.create(
                new NewSeries(r.branchId(), r.docType(), r.fyId(), r.prefix(), r.padding(), r.startValue()));
        return ResponseEntity.status(HttpStatus.CREATED).header(HttpHeaders.ETAG, Versions.etag(s.version())).body(s);
    }

    @Operation(summary = "Change a number series (whole set of values)", description = "If-Match: its version. "
            + "Branch, document type and year can't change. Prefix and digits are locked once a number was issued; "
            + "the next number can be raised, never lowered. Saving without changes keeps the version. Never "
            + "deleted: make it inactive.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "Field errors (COMMON_VALIDATION_FAILED), "
            + "TENANCY_NUMBER_SERIES_TOO_LONG, TENANCY_NUMBER_SERIES_VALUE_TOO_LARGE")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "TENANCY_NUMBER_SERIES_NOT_FOUND (also another tenant's series)")
    @ApiResponse(responseCode = "409", description = "TENANCY_NUMBER_SERIES_LOCKED, TENANCY_NUMBER_SERIES_NEXT_LOWER, "
            + "TENANCY_NUMBER_SERIES_PREFIX_TAKEN, COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<NumberSeries> updateSeries(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody NumberSeriesUpdateRequest r) {
        long version = Versions.fromIfMatch(ifMatch);
        NumberSeries s = service.update(id,
                new SeriesChange(r.prefix(), r.padding(), r.nextValue(), r.active(), version));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(s.version())).body(s);
    }

    /** Limits follow number_series (V202612020900); the combined 16-character rule is the service's. */
    record NewNumberSeriesRequest(
            @NotNull UUID branchId,
            @NotBlank @Pattern(regexp = DOC_TYPE) String docType,
            @NotNull UUID fyId,
            @NotBlank @Pattern(regexp = PREFIX, message = PREFIX_MESSAGE) String prefix,
            @NotNull @Min(1) @Max(9) Integer padding,
            @Min(1) Long startValue) {
    }

    record NumberSeriesUpdateRequest(
            @NotBlank @Pattern(regexp = PREFIX, message = PREFIX_MESSAGE) String prefix,
            @NotNull @Min(1) @Max(9) Integer padding,
            @NotNull @Min(1) Long nextValue,
            @NotNull Boolean active) {
    }
}
