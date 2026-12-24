package com.setupsworks.marunthagam.modules.reporting.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.export.ReportDownload;
import com.setupsworks.marunthagam.modules.reporting.service.SalesmanReportService;
import com.setupsworks.marunthagam.modules.reporting.service.SalesmanReportService.Report;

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

/** Salesman report (WHS-09). Permission is checked in the service; the tenant comes from the token only. */
@RestController
@RequestMapping(path = "/api/v1/reports/salesmen", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Salesman report", description = "Each salesman's customers, sales, returns and commission.")
class SalesmanReportController {

    private final SalesmanReportService service;

    SalesmanReportController(SalesmanReportService service) {
        this.service = service;
    }

    @Operation(operationId = "getSalesmanReport", summary = "Each salesman's customers, bills, sales, returns, net sales and commission for a period",
            description = "Needs reporting.salesman.view. from / to default to the last 30 days. Commission = the salesman's commission percent on net sales, before GST by default (configuration). A salesman is the one on the customer's sales setup. Money is a decimal string.")
    @GetMapping
    Report get(@RequestParam(required = false) UUID branchId, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String q, @RequestParam(required = false) Boolean activeOnly, @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        return service.report(branchId, from, to, q, activeOnly, page, size);
    }

    @Operation(operationId = "exportSalesmanReport", summary = "Download the salesman report as a CSV file", description = "The same filters as the list. Needs reporting.salesman.export; audited.")
    @ApiResponse(responseCode = "200", description = "The file", content = @Content(mediaType = "text/csv", schema = @Schema(type = "string", format = "binary")))
    @GetMapping(path = "/export", produces = { "text/csv", MediaType.APPLICATION_JSON_VALUE })
    void export(@RequestParam(required = false) UUID branchId, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String q, @RequestParam(required = false) Boolean activeOnly, HttpServletResponse response) {
        service.export(branchId, from, to, q, activeOnly, ReportDownload.sink(response));
    }
}
