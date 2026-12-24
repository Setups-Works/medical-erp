package com.setupsworks.marunthagam.modules.reporting.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.reporting.service.PurchaseReportService;
import com.setupsworks.marunthagam.modules.reporting.service.PurchaseReportService.ReportInvoicePage;
import com.setupsworks.marunthagam.modules.reporting.service.PurchaseReportService.ReportItemPage;
import com.setupsworks.marunthagam.modules.reporting.service.PurchaseReportService.ReportSupplierPage;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Purchase history report across all suppliers (RPT-03, {@code reporting.purchase.view}). Permission is checked in
 * the service; tenant from the token only. Read-only.
 */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/reports/purchase", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Purchase history", description = "Purchases across all suppliers, by invoice and by item.")
class PurchaseReportController {

    private final PurchaseReportService service;

    PurchaseReportController(PurchaseReportService service) {
        this.service = service;
    }

    @Operation(summary = "Purchase invoices of all suppliers (page envelope + totals)",
            description = "Newest invoice date first. from / to are inclusive dates on the invoice date. status "
                    + "(POSTED or REVERSED) is omitted for both; drafts never show. q (2+ letters) matches the "
                    + "document number, the supplier's invoice number or the supplier name. totals cover the whole "
                    + "filtered set (not only the page) and count posted invoices only.")
    @ApiResponse(responseCode = "200", description = "The totals and one page of invoices")
    @ApiResponse(responseCode = "400",
            description = "REPORTING_RANGE_INVALID, REPORTING_STATUS_INVALID, REPORTING_SEARCH_TOO_SHORT, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    ReportInvoicePage invoices(@RequestParam(required = false) UUID supplierId,
            @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String status, @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(200) int size) {
        return service.invoices(supplierId, branchId, from, to, status, q, page, size);
    }

    @Operation(operationId = "purchaseReportItems", summary = "What was bought, medicine by medicine (page envelope)",
            description = "Posted invoices only (reversed are excluded), biggest taxable amount first, then name. "
                    + "amount is the sum of the lines' taxable values.")
    @ApiResponse(responseCode = "200", description = "One page of medicines")
    @ApiResponse(responseCode = "400", description = "REPORTING_RANGE_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/items")
    ReportItemPage items(@RequestParam(required = false) UUID supplierId, @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(200) int size) {
        return service.items(supplierId, branchId, from, to, page, size);
    }

    @Operation(summary = "What was bought, supplier by supplier (page envelope)",
            description = "Posted invoices only (reversed are excluded), biggest grand total first, then name. "
                    + "One row per supplier with invoice count, taxable, GST, grand total and last invoice date.")
    @ApiResponse(responseCode = "200", description = "One page of suppliers")
    @ApiResponse(responseCode = "400", description = "REPORTING_RANGE_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/suppliers")
    ReportSupplierPage suppliers(@RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(200) int size) {
        return service.suppliers(branchId, from, to, page, size);
    }
}
