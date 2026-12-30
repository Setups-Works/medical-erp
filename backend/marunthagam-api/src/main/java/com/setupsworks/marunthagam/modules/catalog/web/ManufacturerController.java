package com.setupsworks.marunthagam.modules.catalog.web;

import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.catalog.dto.request.ManufacturerRequest;
import com.setupsworks.marunthagam.modules.catalog.dto.response.ManufacturerPageResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.ManufacturerResponse;
import com.setupsworks.marunthagam.modules.catalog.service.ManufacturerService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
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

/** The Manufacturer master (/masters/manufacturers, CAT-16). Permission checked here; tenant from the token only. */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/manufacturers", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("catalog.item.manage")
@Tag(name = "Manufacturers", description = "The companies that make or sell medicines: GSTIN and contact details.")
class ManufacturerController {

    private final ManufacturerService service;

    ManufacturerController(ManufacturerService service) {
        this.service = service;
    }

    @Operation(summary = "Manufacturers and marketers by name (page envelope)",
            description = "q finds names, GSTINs and contact people containing it (names starting with it first); "
                    + "role = MANUFACTURER or MARKETER keeps companies with that flag; active = true / false filters.")
    @ApiResponse(responseCode = "200", description = "One page of companies")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    ManufacturerPageResponse listManufacturers(@RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) @Pattern(regexp = "MANUFACTURER|MARKETER") String role,
            @RequestParam(required = false) Boolean active,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return service.list(q, role, active, page, size);
    }

    @Operation(summary = "Add a company", description = "At least one of manufacturer / marketer. The GSTIN is "
            + "checked (format, PAN, check character, state) and may belong to one company only.")
    @ApiResponse(responseCode = "201", description = "Added; ETag = its version")
    @ApiResponse(responseCode = "400", description = "CATALOG_COMPANY_ROLE_REQUIRED, CATALOG_GSTIN_INVALID, "
            + "CATALOG_GSTIN_STATE_UNKNOWN, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "409", description = "CATALOG_MANUFACTURER_NAME_TAKEN, CATALOG_GSTIN_TAKEN")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<ManufacturerResponse> createManufacturer(@Valid @RequestBody ManufacturerRequest request) {
        ManufacturerResponse company = service.create(request);
        return ResponseEntity.status(HttpStatus.CREATED).header(HttpHeaders.ETAG, Versions.etag(company.version()))
                .body(company);
    }

    @Operation(summary = "Change a company (whole set of values)", description = "If-Match: its version. Blank text "
            + "clears a field. Saving without changes keeps the version. Never deleted: make it inactive.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "CATALOG_COMPANY_ROLE_REQUIRED, CATALOG_GSTIN_INVALID, "
            + "CATALOG_GSTIN_STATE_UNKNOWN, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "CATALOG_MANUFACTURER_NOT_FOUND (also another tenant's company)")
    @ApiResponse(responseCode = "409", description = "CATALOG_MANUFACTURER_NAME_TAKEN, CATALOG_GSTIN_TAKEN, "
            + "CATALOG_MANUFACTURER_HAS_ACTIVE_BRANDS, COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<ManufacturerResponse> updateManufacturer(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody ManufacturerRequest request) {
        ManufacturerResponse company = service.update(id, request, Versions.fromIfMatch(ifMatch));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(company.version())).body(company);
    }
}
