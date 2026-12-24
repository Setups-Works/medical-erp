package com.setupsworks.marunthagam.modules.catalog.web;

import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.catalog.service.BrandService;
import com.setupsworks.marunthagam.modules.catalog.service.BrandService.Brand;
import com.setupsworks.marunthagam.modules.catalog.service.BrandService.BrandChange;
import com.setupsworks.marunthagam.modules.catalog.service.BrandService.BrandOptions;
import com.setupsworks.marunthagam.modules.catalog.service.BrandService.BrandPage;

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

/** The Brand master (/masters/brands, CAT-16). Permission checked in the service; tenant from the token only. */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/brands", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Brands", description = "Brand names with the company that makes and the company that sells them.")
class BrandController {

    private static final String NO_CONTROL = "[^\\p{Cntrl}]*";

    private final BrandService service;

    BrandController(BrandService service) {
        this.service = service;
    }

    @Operation(summary = "The companies a brand can point at (every active manufacturer)")
    @ApiResponse(responseCode = "200", description = "The companies")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/options")
    BrandOptions brandOptions() {
        return service.options();
    }

    @Operation(summary = "Brands by name (page envelope)",
            description = "q finds names containing it (names starting with it first); companyId matches the "
                    + "manufacturer or the marketer; active = true / false filters.")
    @ApiResponse(responseCode = "200", description = "One page of brands")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    BrandPage listBrands(@RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) UUID companyId,
            @RequestParam(required = false) Boolean active,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return service.list(q, companyId, active, page, size);
    }

    @Operation(summary = "Add a brand", description = "Spaces are tidied; the same name in any case is refused. "
            + "manufacturerId and marketerId are optional and must be active manufacturers of yours.")
    @ApiResponse(responseCode = "201", description = "Added; ETag = its version")
    @ApiResponse(responseCode = "400", description = "CATALOG_MANUFACTURER_INACTIVE, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "CATALOG_MANUFACTURER_NOT_FOUND (also another tenant's)")
    @ApiResponse(responseCode = "409", description = "CATALOG_BRAND_NAME_TAKEN")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Brand> createBrand(@Valid @RequestBody NewBrandRequest r) {
        Brand b = service.create(new BrandChange(BrandService.tidy(r.name()), r.manufacturerId(), r.marketerId(),
                true, 0));
        return ResponseEntity.status(HttpStatus.CREATED).header(HttpHeaders.ETAG, Versions.etag(b.version())).body(b);
    }

    @Operation(summary = "Change a brand (whole set of values)", description = "If-Match: its version. Empty "
            + "manufacturerId / marketerId clear them. Saving without changes keeps the version. Never deleted.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "CATALOG_MANUFACTURER_INACTIVE, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "CATALOG_BRAND_NOT_FOUND, CATALOG_MANUFACTURER_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "CATALOG_BRAND_NAME_TAKEN, COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Brand> updateBrand(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody BrandUpdateRequest r) {
        long version = Versions.fromIfMatch(ifMatch);
        Brand b = service.update(id, new BrandChange(BrandService.tidy(r.name()), r.manufacturerId(),
                r.marketerId(), r.active(), version));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(b.version())).body(b);
    }

    /** Limits follow brand (V202612011800): name 1–120, no control characters. */
    record NewBrandRequest(@NotBlank @Size(max = 120) @Pattern(regexp = NO_CONTROL) String name, UUID manufacturerId,
            UUID marketerId) {
    }

    record BrandUpdateRequest(@NotBlank @Size(max = 120) @Pattern(regexp = NO_CONTROL) String name,
            UUID manufacturerId, UUID marketerId, @NotNull Boolean active) {
    }
}
