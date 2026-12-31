package com.setupsworks.marunthagam.modules.reporting.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.export.ReportDownload;
import com.setupsworks.marunthagam.modules.reporting.service.ProfitReportService;
import com.setupsworks.marunthagam.modules.reporting.service.ProfitReportService.ProfitPage;
import com.setupsworks.marunthagam.modules.reporting.service.ProfitReportService.RatePage;
import com.setupsworks.marunthagam.modules.sales.api.SalesProfit.Grouping;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Profit report (RPT-06, ANX-01). Permission is checked in the service; tenant from the token. */
@RestController
@RequestMapping(path = "/api/v1/reports/profit", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Profit report", description = "Gross margin and price differences.")
class ProfitReportController {

    private final ProfitReportService service;

    ProfitReportController(ProfitReportService service) {
        this.service = service;
    }

    @Operation(summary = "Margin on landed cost by bill, medicine or category")
    @GetMapping
    ProfitPage profit(@RequestParam Grouping by, @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(200) int size) {
        return service.profit(by, branchId, from, to, page, size);
    }

    @Operation(summary = "Buy and sell rate and quantity differences by medicine")
    @GetMapping("/rates")
    RatePage rates(@RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(200) int size) {
        return service.rates(branchId, from, to, page, size);
    }

    @Operation(summary = "Download the profit report (CSV)")
    @GetMapping(path = "/export", produces = "text/csv")
    void export(@RequestParam Grouping by, @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate to,
            HttpServletResponse response) {
        service.exportProfit(by, branchId, from, to, ReportDownload.sink(response));
    }

    @Operation(summary = "Download the rate and quantity differences (CSV)")
    @GetMapping(path = "/rates/export", produces = "text/csv")
    void exportRates(@RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate to,
            HttpServletResponse response) {
        service.exportRates(branchId, from, to, ReportDownload.sink(response));
    }
}
