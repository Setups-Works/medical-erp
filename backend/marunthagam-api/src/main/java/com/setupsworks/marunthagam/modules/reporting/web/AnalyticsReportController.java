package com.setupsworks.marunthagam.modules.reporting.web;

import java.time.LocalDate;
import java.util.UUID;

import jakarta.servlet.http.HttpServletResponse;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.setupsworks.marunthagam.common.export.ReportDownload;
import com.setupsworks.marunthagam.modules.reporting.service.AnalyticsReportService;
import com.setupsworks.marunthagam.modules.reporting.service.AnalyticsReportService.Kind;

import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Analytics reports")
@RestController
@RequestMapping(path = "/api/v1/reports", produces = MediaType.APPLICATION_JSON_VALUE)
class AnalyticsReportController {

    private final AnalyticsReportService service;

    AnalyticsReportController(AnalyticsReportService service) {
        this.service = service;
    }

    @GetMapping("/gst")
    AnalyticsReportService.Report getGstReport(@RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return service.report(Kind.GST, branchId, from, to);
    }

    @GetMapping(path = "/gst/export", produces = { "text/csv", MediaType.APPLICATION_JSON_VALUE })
    void exportGstReport(@RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            HttpServletResponse response) {
        service.export(Kind.GST, branchId, from, to, ReportDownload.sink(response));
    }

    @GetMapping("/cash-flow")
    AnalyticsReportService.Report getCashFlowReport(@RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return service.report(Kind.CASH_FLOW, branchId, from, to);
    }

    @GetMapping(path = "/cash-flow/export", produces = { "text/csv", MediaType.APPLICATION_JSON_VALUE })
    void exportCashFlowReport(@RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            HttpServletResponse response) {
        service.export(Kind.CASH_FLOW, branchId, from, to, ReportDownload.sink(response));
    }

    @GetMapping("/commissions")
    AnalyticsReportService.Report getCommissionReport(@RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return service.report(Kind.COMMISSIONS, branchId, from, to);
    }

    @GetMapping(path = "/commissions/export", produces = { "text/csv", MediaType.APPLICATION_JSON_VALUE })
    void exportCommissionReport(@RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            HttpServletResponse response) {
        service.export(Kind.COMMISSIONS, branchId, from, to, ReportDownload.sink(response));
    }

    @GetMapping("/retention")
    AnalyticsReportService.Report getRetentionReport(@RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return service.report(Kind.RETENTION, branchId, from, to);
    }

    @GetMapping(path = "/retention/export", produces = { "text/csv", MediaType.APPLICATION_JSON_VALUE })
    void exportRetentionReport(@RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            HttpServletResponse response) {
        service.export(Kind.RETENTION, branchId, from, to, ReportDownload.sink(response));
    }
}
