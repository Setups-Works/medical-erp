package com.setupsworks.marunthagam.modules.catalog.web;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import com.setupsworks.marunthagam.modules.catalog.service.MedicineReferenceService;
import com.setupsworks.marunthagam.modules.integrations.api.MedicineReference.Hit;
import com.setupsworks.marunthagam.modules.integrations.api.MedicineReference.Notes;
import com.setupsworks.marunthagam.modules.integrations.api.MedicineReference.Product;
import com.setupsworks.marunthagam.modules.integrations.api.MedicineReference.SearchResult;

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

/** Medicine reference for the Add medicine form (CAT-24): marunthagam-api is the only caller of the data provider. */
@RestController
@RequestMapping(path = "/api/v1/medicine-reference", produces = MediaType.APPLICATION_JSON_VALUE)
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
    ResponseEntity<ReferenceSearch> search(@RequestParam String q, @RequestParam(required = false) Integer limit) {
        SearchResult r = service.search(q, limit);
        Notes n = r.notes();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new ReferenceSearch(r.query(), r.total(),
                r.hits().stream().map(MedicineReferenceController::hit).toList(),
                new ReferenceNotes(n.fuzzy(), n.searchedAs(), n.unitIgnored(), n.ignored()), service.source()));
    }

    @Operation(summary = "One medicine from the reference, by its reference id (DDID…)")
    @ApiResponse(responseCode = "200", description = "The product: name, composition, form, manufacturer, pack, MRP hint")
    @ApiResponse(responseCode = "400", description = "CATALOG_REFERENCE_ID_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "CATALOG_REFERENCE_NOT_FOUND")
    @ApiResponse(responseCode = "429", description = "CATALOG_REFERENCE_RATE_LIMITED")
    @ApiResponse(responseCode = "503", description = "CATALOG_REFERENCE_UNAVAILABLE")
    @GetMapping("/products/{productId}")
    ReferenceProduct product(@PathVariable String productId) {
        Product p = service.product(productId);
        return new ReferenceProduct(p.productId(), p.name(), p.composition(), p.dosageForm(), p.manufacturer(),
                p.packType(), p.packQuantity(), p.packaging(), p.mrp(), p.status(), p.primaryUse(), p.therapeuticClass(),
                p.source(), p.fetchedAt());
    }

    private static ReferenceHit hit(Hit h) {
        return new ReferenceHit(h.productId(), h.name(), h.composition(), h.dosageForm(), h.manufacturer(),
                h.packaging(), h.mrp());
    }

    record ReferenceSearch(String query, int total, List<ReferenceHit> hits, ReferenceNotes notes, String source) {
    }

    record ReferenceNotes(boolean fuzzy, String searchedAs, boolean unitIgnored, List<String> ignored) {
    }

    record ReferenceHit(String productId, String name, String composition, String dosageForm, String manufacturer,
            String packaging, BigDecimal mrp) {
    }

    record ReferenceProduct(String productId, String name, String composition, String dosageForm, String manufacturer,
            String packType, BigDecimal packQuantity, String packaging, BigDecimal mrp, String status,
            List<String> primaryUse, String therapeuticClass, String source, Instant fetchedAt) {
    }
}
