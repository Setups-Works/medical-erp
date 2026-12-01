package com.setupsworks.meno.modules.party.web;

import java.util.UUID;

import com.setupsworks.meno.common.web.Versions;
import com.setupsworks.meno.modules.party.service.SupplierDetailService;
import com.setupsworks.meno.modules.party.service.SupplierDetailService.SupplierDetail;
import com.setupsworks.meno.modules.party.service.SupplierListService;
import com.setupsworks.meno.modules.party.service.SupplierListService.SupplierPage;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Supplier list (PTY-01, {@code party.supplier.view}). Permission is checked in the service; tenant from the token
 * only. Creating and editing suppliers come with the Add supplier and Supplier details pages.
 */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/suppliers", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Suppliers", description = "The supplier master: list and search.")
class SupplierController {

    private final SupplierListService service;
    private final SupplierDetailService details;

    SupplierController(SupplierListService service, SupplierDetailService details) {
        this.service = service;
        this.details = details;
    }

    @Operation(summary = "Suppliers by name (page envelope)",
            description = "q searches name, code, GSTIN and phone (2+ characters; names starting with it come "
                    + "first). active is omitted for all suppliers. Only suppliers, never customers or doctors.")
    @ApiResponse(responseCode = "200", description = "One page of suppliers")
    @ApiResponse(responseCode = "400", description = "PARTY_SEARCH_TOO_SHORT, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    SupplierPage listSuppliers(@RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) Boolean active,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(200) int size) {
        return service.list(q, active, page, size);
    }

    @Operation(summary = "One supplier (Supplier details)", description = "ETag = the supplier's version.")
    @ApiResponse(responseCode = "200", description = "The supplier")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PARTY_SUPPLIER_NOT_FOUND (also a customer or doctor, or "
            + "another tenant's supplier)")
    @GetMapping("/{id}")
    ResponseEntity<SupplierDetail> getSupplier(@PathVariable UUID id) {
        SupplierDetail supplier = details.get(id);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(supplier.version())).body(supplier);
    }
}
