package com.setupsworks.marunthagam.modules.catalog.web;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.catalog.dto.response.ItemHistoryResponse;
import com.setupsworks.marunthagam.modules.catalog.service.ItemHistoryService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** A medicine's change history (CAT-20). Permission checked here; tenant from the token only. */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/items", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("catalog.item.view")
@Tag(name = "Medicines", description = "The medicine master: list, search, filters, read and change one.")
class ItemHistoryController {

    private final ItemHistoryService service;

    ItemHistoryController(ItemHistoryService service) {
        this.service = service;
    }

    @Operation(summary = "Who changed this medicine, newest first (Medicine details)",
            description = "Only this medicine's entries, with the values that changed. Needs catalog.item.view.")
    @ApiResponse(responseCode = "200", description = "The newest changes")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "CATALOG_ITEM_NOT_FOUND (also another tenant's medicine)")
    @GetMapping("/{id}/history")
    List<ItemHistoryResponse> getItemHistory(@PathVariable UUID id,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return service.history(id, size);
    }
}
