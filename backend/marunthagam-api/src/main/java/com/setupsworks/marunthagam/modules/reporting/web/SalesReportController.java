package com.setupsworks.marunthagam.modules.reporting.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.reporting.service.SalesReportService;
import com.setupsworks.marunthagam.modules.reporting.service.SalesReportService.ItemPage;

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

/** Sales reports (RPT-02, {@code reporting.sales.view}). Permission is checked in the service; tenant from the token. */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/reports/sales", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Sales reports", description = "How sales went: item-wise first.")
class SalesReportController {

    private final SalesReportService service;

    SalesReportController(SalesReportService service) {
        this.service = service;
    }

    @Operation(summary = "What sold, medicine by medicine (page envelope)",
            description = "Posted invoices only (drafts and cancelled invoices are excluded), biggest taxable value "
                    + "first, then name. from / to are inclusive dates on the invoice date; q (2+ letters) matches "
                    + "the medicine name or code. taxable and total are sums of the lines' values (total includes GST).")
    @ApiResponse(responseCode = "200", description = "One page of medicines")
    @ApiResponse(responseCode = "400", description = "REPORTING_RANGE_INVALID, REPORTING_SEARCH_TOO_SHORT, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/items")
    ItemPage items(@RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String q, @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(200) int size) {
        return service.items(branchId, from, to, q, page, size);
    }
}
