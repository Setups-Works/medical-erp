package com.setupsworks.marunthagam.modules.reporting.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.reporting.service.BatchSalesReportService;
import com.setupsworks.marunthagam.modules.reporting.service.BatchSalesReportService.BatchPage;
import com.setupsworks.marunthagam.modules.reporting.service.BatchSalesReportService.RecipientPage;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Batch-wise sales and traceability (RPT-14, {@code reporting.batch.view}). Permission is checked in the service; tenant from the token. */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/reports/sales/batches", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Batch-wise sales", description = "What sold from each batch and who received a batch (recalls).")
class BatchSalesReportController {

    private final BatchSalesReportService service;

    BatchSalesReportController(BatchSalesReportService service) {
        this.service = service;
    }

    @Operation(summary = "What sold, batch by batch (page envelope)",
            description = "Posted invoices only, lines that name a batch only; a batch is medicine + batch number "
                    + "across all branches. Latest sale first. from / to are inclusive dates on the invoice date; "
                    + "q (2+ letters) matches the batch number, medicine name or code.")
    @ApiResponse(responseCode = "200", description = "One page of batches")
    @ApiResponse(responseCode = "400", description = "REPORTING_RANGE_INVALID, REPORTING_SEARCH_TOO_SHORT, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    BatchPage batches(@RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String q, @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(200) int size) {
        return service.batches(branchId, from, to, q, page, size);
    }

    @Operation(summary = "Who received a batch (page envelope)",
            description = "One row per invoice line of the batch (medicine + batch number, any branch), newest "
                    + "invoice first, posted invoices only. customerName is the name on the invoice; empty for a "
                    + "walk-in sale with no name. An unknown batch or another business's medicine is simply empty.")
    @ApiResponse(responseCode = "200", description = "One page of recipients")
    @ApiResponse(responseCode = "400", description = "REPORTING_BATCH_NO_INVALID, REPORTING_RANGE_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/recipients")
    RecipientPage recipients(@RequestParam @NotNull UUID itemId, @RequestParam String batchNo,
            @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(200) int size) {
        return service.recipients(itemId, batchNo, branchId, from, to, page, size);
    }
}
