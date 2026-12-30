package com.setupsworks.marunthagam.modules.catalog.web;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.catalog.dto.response.DrugReferenceResponse;
import com.setupsworks.marunthagam.modules.catalog.service.DrugReferenceService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The drug reference panel of a medicine (CAT-21). Permission checked here; tenant from the token only. */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/items", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("catalog.item.view")
@Tag(name = "Medicines", description = "The medicine master: list, search, filters, read and change one.")
class DrugReferenceController {

    private final DrugReferenceService service;

    DrugReferenceController(DrugReferenceService service) {
        this.service = service;
    }

    @Operation(summary = "Drug reference of a medicine, salt by salt (CAT-21)",
            description = "US label sections for a pharmacist to read. available=false: no provider is set up or it did "
                    + "not answer. Reference only; it never fills a field or decides a sale.")
    @ApiResponse(responseCode = "200", description = "One entry per salt; leaflet is null when the source has none")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "CATALOG_ITEM_NOT_FOUND (also another tenant's medicine)")
    @GetMapping("/{id}/drug-reference")
    DrugReferenceResponse getItemDrugReference(@PathVariable UUID id) {
        return service.panel(id);
    }
}
