package com.setupsworks.marunthagam.modules.purchase.web;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.purchase.service.PurchaseImportService;
import com.setupsworks.marunthagam.modules.purchase.service.PurchaseImportService.ItemCodeInput;
import com.setupsworks.marunthagam.modules.purchase.service.PurchaseImportService.SupplierMapping;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The purchase import wizard's memory per supplier (/purchase/import). Permission in the service. */
@RestController
@RequestMapping(path = "/api/v1/purchase-import/mappings/{supplierId}", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Purchase import mapping", description = "Which column and which item code means what, per supplier.")
class PurchaseImportController {

    record ImportItemCodeRequest(@NotBlank(message = "Enter the supplier's code.") @Size(max = 60) String supplierCode,
            @NotNull(message = "Choose a medicine.") UUID itemId) {
    }

    record ImportMappingRequest(@NotNull(message = "Choose the columns.") @Size(max = 20) Map<String, String> columns,
            @Size(max = 5000) List<@Valid ImportItemCodeRequest> items) {
    }

    private final PurchaseImportService service;

    PurchaseImportController(PurchaseImportService service) {
        this.service = service;
    }

    @Operation(summary = "The fields, and what this supplier's columns and item codes meant last time")
    @ApiResponse(responseCode = "200", description = "Empty columns and items the first time")
    @ApiResponse(responseCode = "404", description = "PARTY_SUPPLIER_NOT_FOUND")
    @GetMapping
    SupplierMapping getImportMapping(@PathVariable UUID supplierId) {
        return service.get(supplierId);
    }

    @Operation(summary = "Remember the columns and item codes")
    @ApiResponse(responseCode = "200", description = "Saved")
    @ApiResponse(responseCode = "400", description = "PURCHASE_IMPORT_COLUMN_REQUIRED and other PURCHASE_IMPORT_ codes")
    @PutMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    SupplierMapping saveImportMapping(@PathVariable UUID supplierId, @Valid @RequestBody ImportMappingRequest r) {
        return service.save(supplierId, r.columns(), r.items() == null ? List.of()
                : r.items().stream().map(i -> new ItemCodeInput(i.supplierCode(), i.itemId())).toList());
    }
}
