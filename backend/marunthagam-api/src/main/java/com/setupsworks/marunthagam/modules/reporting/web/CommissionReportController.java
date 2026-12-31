package com.setupsworks.marunthagam.modules.reporting.web;

import java.time.LocalDate;

import com.setupsworks.marunthagam.common.export.ReportDownload;
import com.setupsworks.marunthagam.modules.reporting.service.CommissionReportService;
import com.setupsworks.marunthagam.modules.reporting.service.CommissionReportService.Report;
import com.setupsworks.marunthagam.modules.sales.api.CommissionFigures;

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

/** Commission report (PTY-28). Permission is checked in the service; the tenant comes from the token only. */
@RestController
@RequestMapping(path = "/api/v1/reports/agent-commission", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Commission report", description = "What each agent or salesman earns, customer by customer.")
class CommissionReportController {

    private final CommissionReportService service;

    CommissionReportController(CommissionReportService service) {
        this.service = service;
    }

    @Operation(operationId = "getAgentCommissionReport", summary = "Commission of each agent or salesman for a period",
            description = "Needs reporting.commission.view. type defaults to AGENT, from / to to the last 30 days. "
                    + "Commission = the customer's own percent, else the master's, on net sales. Money is a decimal string.")
    @GetMapping
    Report get(@RequestParam(required = false) CommissionFigures.Payee type,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String q, @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size) {
        return service.report(type, from, to, q, page, size);
    }

    @Operation(operationId = "exportAgentCommissionReport", summary = "Download the commission report as a CSV file",
            description = "The same filters as the list. Needs reporting.commission.export; audited.")
    @ApiResponse(responseCode = "200", description = "The file",
            content = @Content(mediaType = "text/csv", schema = @Schema(type = "string", format = "binary")))
    @GetMapping(path = "/export", produces = { "text/csv", MediaType.APPLICATION_JSON_VALUE })
    void export(@RequestParam(required = false) CommissionFigures.Payee type,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String q, HttpServletResponse response) {
        service.export(type, from, to, q, ReportDownload.sink(response));
    }
}
