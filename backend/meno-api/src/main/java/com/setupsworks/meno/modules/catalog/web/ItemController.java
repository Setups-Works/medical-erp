package com.setupsworks.meno.modules.catalog.web;

import java.util.UUID;

import com.setupsworks.meno.modules.catalog.service.ItemListService;
import com.setupsworks.meno.modules.catalog.service.ItemListService.ItemListOptions;
import com.setupsworks.meno.modules.catalog.service.ItemListService.ItemPage;
import com.setupsworks.meno.modules.catalog.service.ItemListService.Query;
import com.setupsworks.meno.modules.catalog.service.ItemListService.StatusFilter;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Medicine list (/masters/items, CAT-01). Needs {@code catalog.item.view} (checked in the service); tenant from the
 * token only. Creating and editing medicines come with the Add / Edit medicine pages.
 */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem (with
// @Validated the AOP check throws ConstraintViolationException, which no handler maps, so it would be a 500).
@RestController
@RequestMapping(path = "/api/v1/items", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Medicines", description = "The medicine master: list, search and filters.")
class ItemController {

    private final ItemListService service;

    ItemController(ItemListService service) {
        this.service = service;
    }

    @Operation(summary = "Filter lists: manufacturers and dosage forms in use, and the drug schedules")
    @ApiResponse(responseCode = "200", description = "The filter lists")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/options")
    ItemListOptions itemListOptions() {
        return service.options();
    }

    @Operation(summary = "Medicines by name (page envelope)",
            description = "q searches name, brand, generic name, composition and code (2+ letters; names starting "
                    + "with it come first). schedule is a code from the options or NONE for \"not set yet\".")
    @ApiResponse(responseCode = "200", description = "One page of medicines")
    @ApiResponse(responseCode = "400", description = "CATALOG_SEARCH_TOO_SHORT, CATALOG_SCHEDULE_UNKNOWN, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    ItemPage listItems(@RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) UUID manufacturerId,
            @RequestParam(required = false) @Size(max = 60) String dosageForm,
            @RequestParam(required = false) @Size(max = 10) String schedule,
            @RequestParam(defaultValue = "ACTIVE") StatusFilter status,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return service.list(new Query(q, manufacturerId, dosageForm, schedule, status, page, size));
    }
}
