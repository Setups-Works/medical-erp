package com.setupsworks.marunthagam.modules.catalog.web;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.catalog.dto.request.ItemStatusFilter;
import com.setupsworks.marunthagam.modules.catalog.dto.response.ItemListOptionsResponse;
import com.setupsworks.marunthagam.modules.catalog.dto.response.ItemPageResponse;
import com.setupsworks.marunthagam.modules.catalog.service.ItemListService;
import com.setupsworks.marunthagam.security.RequiresPermission;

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

/** The Medicine list (/masters/items, CAT-01). Permission checked here; tenant from the token only. */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/items", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("catalog.item.view")
@Tag(name = "Medicines", description = "The medicine master: list, search, filters, read and change one.")
class ItemListController {

    private final ItemListService service;

    ItemListController(ItemListService service) {
        this.service = service;
    }

    @Operation(summary = "Filter lists: manufacturers and dosage forms in use, and the drug schedules")
    @ApiResponse(responseCode = "200", description = "The filter lists")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/options")
    ItemListOptionsResponse itemListOptions() {
        return service.options();
    }

    @Operation(summary = "Medicines by name (page envelope)",
            description = "q searches name, brand, generic name, composition and code (2+ letters; names starting "
                    + "with it come first). schedule is a code from the options or NONE for \"not set yet\".")
    @ApiResponse(responseCode = "200", description = "One page of medicines")
    @ApiResponse(responseCode = "400", description = "CATALOG_SEARCH_TOO_SHORT, CATALOG_SCHEDULE_UNKNOWN, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    ItemPageResponse listItems(@RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) UUID manufacturerId,
            @RequestParam(required = false) @Size(max = 60) String dosageForm,
            @RequestParam(required = false) @Size(max = 10) String schedule,
            @RequestParam(defaultValue = "ACTIVE") ItemStatusFilter status,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size) {
        return service.list(q, manufacturerId, dosageForm, schedule, status, page, size);
    }
}
