package com.setupsworks.marunthagam.modules.catalog.web;

import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.catalog.service.UnitService;
import com.setupsworks.marunthagam.modules.catalog.service.UnitService.Unit;
import com.setupsworks.marunthagam.modules.catalog.service.UnitService.UnitChange;
import com.setupsworks.marunthagam.modules.catalog.service.UnitService.UnitPage;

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

/** The Unit master (/masters/units, CAT-17). Permissions are checked in the service; tenant from the token only. */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/units", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Units", description = "The units stock is counted and sold in (tablet, strip, ml).")
class UnitController {

    private static final String NO_CONTROL = "[^\\p{Cntrl}]*";
    /** 1–10 letters or digits; spaces around it are trimmed and the service stores it upper-case. */
    private static final String CODE = "\\s*[A-Za-z0-9]{1,10}\\s*";
    private static final String CODE_MESSAGE = "Use 1 to 10 letters or digits.";

    private final UnitService service;

    UnitController(UnitService service) {
        this.service = service;
    }

    @Operation(summary = "Units by code or name (page envelope)", description = "q finds codes and names containing "
            + "it (those starting with it first); active = true / false filters.")
    @ApiResponse(responseCode = "200", description = "One page of units")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    UnitPage listUnits(@RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) Boolean active,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return service.list(q, active, page, size);
    }

    @Operation(summary = "Add a unit", description = "The code is stored upper-case and must be free in any case; the "
            + "name must be free ignoring case and extra spaces.")
    @ApiResponse(responseCode = "201", description = "Added; ETag = its version")
    @ApiResponse(responseCode = "400", description = "Field errors (COMMON_VALIDATION_FAILED)")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "409", description = "CATALOG_UNIT_CODE_TAKEN, CATALOG_UNIT_NAME_TAKEN")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Unit> createUnit(@Valid @RequestBody NewUnitRequest r) {
        Unit u = service.create(new UnitChange(r.code(), r.name(), r.allowsDecimal(), true, 0));
        return ResponseEntity.status(HttpStatus.CREATED).header(HttpHeaders.ETAG, Versions.etag(u.version())).body(u);
    }

    @Operation(summary = "Change a unit (whole set of values)", description = "If-Match: its version. Saving without "
            + "changes keeps the version. Never deleted: make it inactive.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "Field errors (COMMON_VALIDATION_FAILED)")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "CATALOG_UNIT_NOT_FOUND (also another tenant's unit)")
    @ApiResponse(responseCode = "409", description = "CATALOG_UNIT_CODE_TAKEN, CATALOG_UNIT_NAME_TAKEN, "
            + "COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Unit> updateUnit(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody UnitUpdateRequest r) {
        long version = Versions.fromIfMatch(ifMatch);
        Unit u = service.update(id, new UnitChange(r.code(), r.name(), r.allowsDecimal(), r.active(), version));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(u.version())).body(u);
    }

    /** Limits follow unit (V202612012100): code 1–10 letters or digits, name 1–200 with no control characters. */
    record NewUnitRequest(
            @NotBlank @Pattern(regexp = CODE, message = CODE_MESSAGE) String code,
            @NotBlank @Size(max = 200) @Pattern(regexp = NO_CONTROL) String name,
            @NotNull Boolean allowsDecimal) {
    }

    record UnitUpdateRequest(
            @NotBlank @Pattern(regexp = CODE, message = CODE_MESSAGE) String code,
            @NotBlank @Size(max = 200) @Pattern(regexp = NO_CONTROL) String name,
            @NotNull Boolean allowsDecimal,
            @NotNull Boolean active) {
    }
}
