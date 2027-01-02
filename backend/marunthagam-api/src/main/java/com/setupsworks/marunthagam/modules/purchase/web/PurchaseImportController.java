package com.setupsworks.marunthagam.modules.purchase.web;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.dto.request.ImportMappingRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.response.SupplierMappingResponse;
import com.setupsworks.marunthagam.modules.purchase.service.PurchaseImportService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The purchase import wizard's memory per supplier (/purchase/import). Permission is checked here. */
@RestController
@RequestMapping(path = "/api/v1/purchase-import/mappings/{supplierId}", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Purchase import mapping", description = "Which column and which item code means what, per supplier.")
@RequiresPermission("purchase.import.manage")
class PurchaseImportController {

    private final PurchaseImportService service;

    PurchaseImportController(PurchaseImportService service) {
        this.service = service;
    }

    @Operation(summary = "The fields, and what this supplier's columns and item codes meant last time")
    @ApiResponse(responseCode = "200", description = "Empty columns and items the first time")
    @ApiResponse(responseCode = "404", description = "PARTY_SUPPLIER_NOT_FOUND")
    @GetMapping
    SupplierMappingResponse getImportMapping(@PathVariable UUID supplierId) {
        return service.get(supplierId);
    }

    @Operation(summary = "Remember the columns and item codes")
    @ApiResponse(responseCode = "200", description = "Saved")
    @ApiResponse(responseCode = "400", description = "PURCHASE_IMPORT_COLUMN_REQUIRED and other PURCHASE_IMPORT_ codes")
    @PutMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    SupplierMappingResponse saveImportMapping(@PathVariable UUID supplierId, @Valid @RequestBody ImportMappingRequest r) {
        return service.save(supplierId, r);
    }
}
