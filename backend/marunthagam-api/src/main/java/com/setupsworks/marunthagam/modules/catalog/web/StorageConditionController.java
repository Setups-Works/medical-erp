package com.setupsworks.marunthagam.modules.catalog.web;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.catalog.service.StorageConditionService;
import com.setupsworks.marunthagam.modules.catalog.service.StorageConditionService.StorageChange;
import com.setupsworks.marunthagam.modules.catalog.service.StorageConditionService.StorageCondition;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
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

/** Storage conditions (/masters/categories, CAT-06). Permission checked in the service. */
@RestController
@RequestMapping(path = "/api/v1/storage-conditions", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Storage conditions", description = "How medicines are stored: temperature range and cold chain.")
class StorageConditionController {

    private static final String NO_CONTROL = "[^\\p{Cntrl}]*";

    private final StorageConditionService service;

    StorageConditionController(StorageConditionService service) {
        this.service = service;
    }

    @Operation(summary = "All storage conditions by name", description = "active = true / false filters by status.")
    @ApiResponse(responseCode = "200", description = "The storage conditions")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    List<StorageCondition> listStorageConditions(@RequestParam(required = false) Boolean active) {
        return service.list(active);
    }

    @Operation(summary = "Add a storage condition")
    @ApiResponse(responseCode = "201", description = "Added; ETag = its version")
    @ApiResponse(responseCode = "400", description = "CATALOG_STORAGE_RANGE_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "409", description = "CATALOG_STORAGE_NAME_TAKEN")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<StorageCondition> createStorageCondition(@Valid @RequestBody StorageConditionRequest r) {
        StorageCondition c = service.create(change(r, 0));
        return ResponseEntity.status(HttpStatus.CREATED).header(HttpHeaders.ETAG, Versions.etag(c.version())).body(c);
    }

    @Operation(summary = "Change a storage condition (whole set of values)", description = "If-Match: its version. "
            + "Saving without changes keeps the version. Never deleted: make it inactive.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "CATALOG_STORAGE_RANGE_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "CATALOG_STORAGE_NOT_FOUND (also another tenant's)")
    @ApiResponse(responseCode = "409", description = "CATALOG_STORAGE_NAME_TAKEN, COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<StorageCondition> updateStorageCondition(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody StorageConditionRequest r) {
        StorageCondition c = service.update(id, change(r, Versions.fromIfMatch(ifMatch)));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(c.version())).body(c);
    }

    private static StorageChange change(StorageConditionRequest r, long version) {
        return new StorageChange(r.name().trim(), r.minTempC(), r.maxTempC(), r.coldChain(),
                r.active() == null || r.active(), version);
    }

    /** Limits follow storage_condition (V202612011400): name 1–100, temperatures -100…100 with one decimal. */
    record StorageConditionRequest(
            @NotBlank @Size(max = 100) @Pattern(regexp = NO_CONTROL) String name,
            @DecimalMin("-100") @DecimalMax("100") @Digits(integer = 3, fraction = 1) BigDecimal minTempC,
            @DecimalMin("-100") @DecimalMax("100") @Digits(integer = 3, fraction = 1) BigDecimal maxTempC,
            @NotNull Boolean coldChain,
            Boolean active) {
    }
}
