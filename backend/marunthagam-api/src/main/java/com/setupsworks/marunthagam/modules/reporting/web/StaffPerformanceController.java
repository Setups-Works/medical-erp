package com.setupsworks.marunthagam.modules.reporting.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.export.ReportDownload;
import com.setupsworks.marunthagam.modules.reporting.service.StaffPerformanceReportService;
import com.setupsworks.marunthagam.modules.reporting.service.StaffPerformanceReportService.CounterPage;
import com.setupsworks.marunthagam.modules.reporting.service.StaffPerformanceReportService.Report;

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

/** Staff performance (ANX-08). Permission is checked in the service; the tenant comes from the token only. */
@RestController
@RequestMapping(path = "/api/v1/reports/staff-performance", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Staff performance", description = "Sales, discounts, returns and cancellations by person, salesman, outlet and counter.")
class StaffPerformanceController {

    private final StaffPerformanceReportService service;

    StaffPerformanceController(StaffPerformanceReportService service) {
        this.service = service;
    }

    @Operation(operationId = "getStaffPerformance", summary = "Bills, sales, average bill, discounts, returns and cancellations per person, salesman or outlet",
            description = "Needs reporting.staff.view. by = USER, SALESMAN or BRANCH (400 REPORTING_STAFF_BY_INVALID); from / to default to the last 30 days. A salesman is the one on the customer's sales setup. Money is a decimal string.")
    @GetMapping
    Report get(@RequestParam String by, @RequestParam(required = false) UUID branchId, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to, @RequestParam(required = false) String q, @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        return service.report(by, branchId, from, to, q, page, size);
    }

    @Operation(operationId = "getStaffCounters", summary = "The counter shifts of the POS register: cashier, bills, sales and average bill", description = "Needs reporting.staff.view.")
    @GetMapping("/counters")
    CounterPage counters(@RequestParam(required = false) UUID branchId, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) Integer page, @RequestParam(required = false) Integer size) {
        return service.counters(branchId, from, to, page, size);
    }

    @Operation(operationId = "exportStaffPerformance", summary = "Download the staff performance as a CSV file", description = "The same filters as the list. Needs reporting.staff.export; audited.")
    @ApiResponse(responseCode = "200", description = "The file", content = @Content(mediaType = "text/csv", schema = @Schema(type = "string", format = "binary")))
    @GetMapping(path = "/export", produces = { "text/csv", MediaType.APPLICATION_JSON_VALUE })
    void export(@RequestParam String by, @RequestParam(required = false) UUID branchId, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to, @RequestParam(required = false) String q, HttpServletResponse response) {
        service.export(by, branchId, from, to, q, ReportDownload.sink(response));
    }
}
