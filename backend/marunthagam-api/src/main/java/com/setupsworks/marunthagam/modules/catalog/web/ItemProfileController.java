package com.setupsworks.marunthagam.modules.catalog.web;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.catalog.dto.response.ItemProfileResponse;
import com.setupsworks.marunthagam.modules.catalog.service.ItemProfileService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** A medicine's product profile (CAT-25). Permission checked here; tenant from the token only. */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/items", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("catalog.item.view")
@Tag(name = "Medicines", description = "The medicine master: list, search, filters, read and change one.")
class ItemProfileController {

    private final ItemProfileService service;

    ItemProfileController(ItemProfileService service) {
        this.service = service;
    }

    @Operation(summary = "A medicine's product profile: department, units, shelf life, the GST in force and its barcodes")
    @ApiResponse(responseCode = "200", description = "The profile")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "CATALOG_ITEM_NOT_FOUND (also another tenant's medicine)")
    @GetMapping("/{id}/profile")
    ItemProfileResponse getItemProfile(@PathVariable UUID id) {
        return service.get(id);
    }
}
