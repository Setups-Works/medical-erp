package com.setupsworks.marunthagam.modules.reporting.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.export.ReportDownload;
import com.setupsworks.marunthagam.modules.reporting.service.SalesPerformanceService;
import com.setupsworks.marunthagam.modules.reporting.service.SalesPerformanceService.Report;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Sales performance (ANX-03, WHS-09). Permission is checked in the service; the tenant comes from the token only. */
@RestController
@RequestMapping(path = "/api/v1/reports/sales-performance", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Sales performance", description = "Customers, salesmen, medicines and suppliers: top, growing, declining and dormant against the period before.")
class SalesPerformanceController {

    private final SalesPerformanceService service;

    SalesPerformanceController(SalesPerformanceService service) {
        this.service = service;
    }

    @Operation(operationId = "getSalesPerformance", summary = "Customers, salesmen, medicines or suppliers in a period against the period just before it",
            description = "view = CUSTOMER (needs reporting.salesregister.view), SALESMAN (reporting.salesman.view), PRODUCT (reporting.sales.view) or VENDOR (reporting.purchase.view); else 400 REPORTING_PERFORMANCE_VIEW_INVALID. "
                    + "from / to default to the last 90 days (configuration); status = NEW, GROWING, STEADY, DECLINING or DORMANT. DECLINING and DORMANT list the biggest fall first, everything else the biggest amount first. "
                    + "Posted documents with GST, before returns. Money is a decimal string.")
    @GetMapping
    Report get(@RequestParam String view, @RequestParam(required = false) UUID branchId, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to, @RequestParam(required = false) String q, @RequestParam(required = false) String status,
            @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        return service.report(view, branchId, from, to, q, status, page, size);
    }

    @Operation(operationId = "exportSalesPerformance", summary = "Download the sales performance as a CSV file",
            description = "The same filters as the list. Needs the export permission of the view: reporting.salesregister.export, reporting.salesman.export, reporting.sales.export or reporting.purchase.export; audited.")
    @ApiResponse(responseCode = "200", description = "The file", content = @Content(mediaType = "text/csv", schema = @Schema(type = "string", format = "binary")))
    @GetMapping(path = "/export", produces = { "text/csv", MediaType.APPLICATION_JSON_VALUE })
    void export(@RequestParam String view, @RequestParam(required = false) UUID branchId, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to, @RequestParam(required = false) String q, @RequestParam(required = false) String status,
            HttpServletResponse response) {
        service.export(view, branchId, from, to, q, status, ReportDownload.sink(response));
    }
}
