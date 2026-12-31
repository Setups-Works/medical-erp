package com.setupsworks.marunthagam.modules.catalog.web;

import com.setupsworks.marunthagam.modules.catalog.dto.response.ReferenceProductResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.ReferenceSearchResponse;
import com.setupsworks.marunthagam.modules.catalog.service.MedicineReferenceService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Medicine reference for the Add medicine form (CAT-24): marunthagam-api is the only caller of the data provider. Permission checked here; tenant from the token only. */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/medicine-reference", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("catalog.item.manage")
@Tag(name = "Medicine reference", description = "Search an Indian medicine data source to pre-fill the Add medicine form.")
class MedicineReferenceController {

    private final MedicineReferenceService service;

    MedicineReferenceController(MedicineReferenceService service) {
        this.service = service;
    }

    @Operation(summary = "Search the medicine reference by brand, salt or pack",
            description = "Needs 2 to 80 characters. Never cached. The notes say when the provider guessed (fuzzy "
                    + "spelling, a unit it ignored). If the provider is down the form is filled by hand.")
    @ApiResponse(responseCode = "200", description = "Matches (may be empty) and the provider's notes")
    @ApiResponse(responseCode = "400", description = "CATALOG_REFERENCE_QUERY_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "429", description = "CATALOG_REFERENCE_RATE_LIMITED")
    @ApiResponse(responseCode = "503", description = "CATALOG_REFERENCE_UNAVAILABLE (also when no provider is set)")
    @GetMapping("/search")
    ResponseEntity<ReferenceSearchResponse> search(@RequestParam String q, @RequestParam(required = false) Integer limit) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.search(q, limit));
    }

    @Operation(summary = "One medicine from the reference, by its reference id (DDID…)")
    @ApiResponse(responseCode = "200", description = "The product: name, composition, form, manufacturer, pack, MRP hint")
    @ApiResponse(responseCode = "400", description = "CATALOG_REFERENCE_ID_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "CATALOG_REFERENCE_NOT_FOUND")
    @ApiResponse(responseCode = "429", description = "CATALOG_REFERENCE_RATE_LIMITED")
    @ApiResponse(responseCode = "503", description = "CATALOG_REFERENCE_UNAVAILABLE")
    @GetMapping("/products/{productId}")
    ReferenceProductResponse product(@PathVariable String productId) {
        return service.product(productId);
    }
}
