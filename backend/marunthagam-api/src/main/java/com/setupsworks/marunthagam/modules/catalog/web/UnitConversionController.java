package com.setupsworks.marunthagam.modules.catalog.web;

import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.catalog.service.UnitConversionService;
import com.setupsworks.marunthagam.modules.catalog.service.UnitConversionService.UnitConversion;
import com.setupsworks.marunthagam.modules.catalog.service.UnitConversionService.UnitConversionList;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Unit conversions (/masters/units/conversions, CAT-17). Permissions are checked in the service; tenant from the token only. */
@RestController
@RequestMapping(path = "/api/v1/unit-conversions", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Unit conversions", description = "How many of a smaller unit one larger unit holds (box, strip, tablet).")
class UnitConversionController {

    /** Up to 11 whole digits and 3 decimals, as a quantity (FRS validation catalogue); the service checks it is above 1. */
    private static final String FACTOR = "\\s*\\d{1,11}(\\.\\d{1,3})?\\s*";
    private static final String FACTOR_MESSAGE = "Enter a number above 1, with up to 3 decimals.";

    private final UnitConversionService service;

    UnitConversionController(UnitConversionService service) {
        this.service = service;
    }

    @Operation(summary = "Conversions and the chains they make", description = "Each conversion (larger unit, smaller "
            + "unit, factor) and each chain from its largest unit down, with the factor of every step and in total.")
    @ApiResponse(responseCode = "200", description = "Conversions and chains")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    UnitConversionList listUnitConversions() {
        return service.list();
    }

    @Operation(summary = "Add a conversion", description = "1 larger unit = factor smaller units. A unit converts into "
            + "one smaller unit only; chains are built by following conversions.")
    @ApiResponse(responseCode = "201", description = "Added; ETag = its version")
    @ApiResponse(responseCode = "400", description = "Field errors, CATALOG_UNIT_CONVERSION_FACTOR, "
            + "CATALOG_UNIT_CONVERSION_SAME_UNIT")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "CATALOG_UNIT_NOT_FOUND (also another business's unit)")
    @ApiResponse(responseCode = "409", description = "CATALOG_UNIT_CONVERSION_EXISTS, CATALOG_UNIT_CONVERSION_LOOP, "
            + "CATALOG_UNIT_CONVERSION_FRACTION, CATALOG_UNIT_INACTIVE")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<UnitConversion> createUnitConversion(@Valid @RequestBody NewUnitConversionRequest r) {
        UnitConversion c = service.create(r.fromUnitId(), r.toUnitId(), r.factor());
        return ResponseEntity.status(HttpStatus.CREATED).header(HttpHeaders.ETAG, Versions.etag(c.version())).body(c);
    }

    @Operation(summary = "Change a conversion's factor", description = "If-Match: its version. The units cannot be "
            + "changed: remove it and add another. Saving the same factor keeps the version.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "Field errors, CATALOG_UNIT_CONVERSION_FACTOR")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "CATALOG_UNIT_CONVERSION_NOT_FOUND (also another business's)")
    @ApiResponse(responseCode = "409", description = "CATALOG_UNIT_CONVERSION_FRACTION, COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<UnitConversion> updateUnitConversion(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody UnitConversionFactorRequest r) {
        UnitConversion c = service.update(id, r.factor(), Versions.fromIfMatch(ifMatch));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(c.version())).body(c);
    }

    @Operation(summary = "Remove a conversion", description = "For a conversion added by mistake. Nothing uses "
            + "conversions yet; once medicines and stock do, a conversion in use cannot be removed.")
    @ApiResponse(responseCode = "204", description = "Removed")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "CATALOG_UNIT_CONVERSION_NOT_FOUND (also another business's)")
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void deleteUnitConversion(@PathVariable UUID id) {
        service.delete(id);
    }

    record NewUnitConversionRequest(
            @NotNull(message = "Choose the larger unit.") UUID fromUnitId,
            @NotNull(message = "Choose the smaller unit.") UUID toUnitId,
            @NotBlank(message = FACTOR_MESSAGE) @Pattern(regexp = FACTOR, message = FACTOR_MESSAGE) String factor) {
    }

    record UnitConversionFactorRequest(
            @NotBlank(message = FACTOR_MESSAGE) @Pattern(regexp = FACTOR, message = FACTOR_MESSAGE) String factor) {
    }
}
