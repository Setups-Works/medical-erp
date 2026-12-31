package com.setupsworks.marunthagam.modules.reporting.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.reporting.service.SupplierPurchaseService;
import com.setupsworks.marunthagam.modules.reporting.service.SupplierPurchaseService.SupplierInvoicePage;
import com.setupsworks.marunthagam.modules.reporting.service.SupplierPurchaseService.SupplierItemPage;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Supplier purchase register (RPT-03, {@code reporting.purchase.view}). Permission is checked in the service; tenant
 * from the token only. Read-only.
 */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/reports/purchase/suppliers", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Purchase register", description = "Purchases from one supplier, by invoice and by item.")
class SupplierPurchaseController {

    private final SupplierPurchaseService service;

    SupplierPurchaseController(SupplierPurchaseService service) {
        this.service = service;
    }

    @Operation(summary = "A supplier's purchase invoices (page envelope + totals)",
            description = "Newest invoice date first. from / to are inclusive dates on the invoice date. status "
                    + "(POSTED or REVERSED) is omitted for both; drafts never show. summary counts posted "
                    + "invoices in the date range only.")
    @ApiResponse(responseCode = "200", description = "The supplier, the summary and one page of invoices")
    @ApiResponse(responseCode = "400", description = "REPORTING_RANGE_INVALID, REPORTING_STATUS_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PARTY_SUPPLIER_NOT_FOUND (also another tenant's supplier)")
    @GetMapping("/{supplierId}/invoices")
    SupplierInvoicePage invoices(@PathVariable UUID supplierId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(200) int size) {
        return service.invoices(supplierId, from, to, status, page, size);
    }

    @Operation(summary = "What was bought from a supplier, item by item (page envelope)",
            description = "Posted invoices only, biggest taxable value first.")
    @ApiResponse(responseCode = "200", description = "The supplier and one page of items")
    @ApiResponse(responseCode = "400", description = "REPORTING_RANGE_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PARTY_SUPPLIER_NOT_FOUND (also another tenant's supplier)")
    @GetMapping("/{supplierId}/items")
    SupplierItemPage items(@PathVariable UUID supplierId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(200) int size) {
        return service.items(supplierId, from, to, page, size);
    }
}
