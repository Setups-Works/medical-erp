package com.setupsworks.marunthagam.modules.catalog.web;

import com.setupsworks.marunthagam.modules.catalog.service.ItemSearchService;
import com.setupsworks.marunthagam.modules.catalog.service.ItemSearchService.ItemHits;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import org.springframework.http.MediaType;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Type-ahead medicine search. Permission is checked in the service; tenant from the token only. */
@RestController
@Validated
@RequestMapping(path = "/api/v1/items/search", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Medicine search", description = "Fast search by name, composition, code or barcode.")
class ItemSearchController {

    private final ItemSearchService service;

    ItemSearchController(ItemSearchService service) {
        this.service = service;
    }

    @Operation(summary = "Search active medicines by name, brand, composition, code or barcode",
            description = "An exact barcode or code comes first, then names starting with the text.")
    @ApiResponse(responseCode = "200", description = "The best matches")
    @ApiResponse(responseCode = "400", description = "CATALOG_SEARCH_TOO_SHORT (under 2 characters)")
    @GetMapping
    ItemHits searchItems(@RequestParam @Size(max = 100) String q,
            @RequestParam(defaultValue = "10") @Min(1) @Max(20) int limit) {
        return service.search(q, limit);
    }
}
