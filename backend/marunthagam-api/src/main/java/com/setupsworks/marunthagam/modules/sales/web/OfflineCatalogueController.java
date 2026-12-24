package com.setupsworks.marunthagam.modules.sales.web;

import java.util.UUID;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.setupsworks.marunthagam.modules.sales.service.OfflineCatalogueService;
import com.setupsworks.marunthagam.modules.sales.service.OfflineCatalogueService.Catalogue;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Offline bills")
@RestController
@RequestMapping(path = "/api/v1/pos/offline-catalogue", produces = org.springframework.http.MediaType.APPLICATION_JSON_VALUE)
class OfflineCatalogueController {

    private final OfflineCatalogueService service;

    OfflineCatalogueController(OfflineCatalogueService service) {
        this.service = service;
    }

    @Operation(summary = "The counter's read-only copy of a branch, for billing offline",
            description = "deviceId: the registered computer (its branch is used); else branchId, or the only branch the person works at. No customer, patient or cost data.")
    @ApiResponse(responseCode = "200", description = "Medicines with sellable stock, limits and settings")
    @ApiResponse(responseCode = "404", description = "SYNC_DEVICE_NOT_FOUND or SALES_POS_BRANCH_NOT_FOUND")
    @GetMapping
    Catalogue offlineCatalogue(@RequestParam(required = false) UUID deviceId, @RequestParam(required = false) UUID branchId) {
        return service.catalogue(deviceId, branchId);
    }
}
