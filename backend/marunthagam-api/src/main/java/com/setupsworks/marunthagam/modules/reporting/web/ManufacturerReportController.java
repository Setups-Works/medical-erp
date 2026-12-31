package com.setupsworks.marunthagam.modules.reporting.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.export.ReportDownload;
import com.setupsworks.marunthagam.modules.reporting.service.ManufacturerReportService;
import com.setupsworks.marunthagam.modules.reporting.service.ManufacturerReportService.Report;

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

/** Manufacturer-wise reports (RPT-20). Permission is checked in the service; the tenant comes from the token only. */
@RestController
@RequestMapping(path = "/api/v1/reports/manufacturers", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Manufacturer-wise reports", description = "Sales, returns, stock and expiry by manufacturer.")
class ManufacturerReportController {

    private final ManufacturerReportService service;

    ManufacturerReportController(ManufacturerReportService service) {
        this.service = service;
    }

    @Operation(operationId = "getManufacturerReport", summary = "Sales and returns of a period and today's stock and expiry, per manufacturer",
            description = "Needs reporting.manufacturer.view. from / to default to the last 90 days (configuration); q matches the manufacturer's name (2+ letters). Medicines with no manufacturer are one row. Money is a decimal string, before GST.")
    @GetMapping
    Report get(@RequestParam(required = false) UUID branchId, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String q, @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        return service.report(branchId, from, to, q, page, size);
    }

    @Operation(operationId = "exportManufacturerReport", summary = "Download the manufacturer-wise report as a CSV file", description = "The same filters as the list. Needs reporting.manufacturer.export; audited.")
    @ApiResponse(responseCode = "200", description = "The file", content = @Content(mediaType = "text/csv", schema = @Schema(type = "string", format = "binary")))
    @GetMapping(path = "/export", produces = { "text/csv", MediaType.APPLICATION_JSON_VALUE })
    void export(@RequestParam(required = false) UUID branchId, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String q, HttpServletResponse response) {
        service.export(branchId, from, to, q, ReportDownload.sink(response));
    }
}
