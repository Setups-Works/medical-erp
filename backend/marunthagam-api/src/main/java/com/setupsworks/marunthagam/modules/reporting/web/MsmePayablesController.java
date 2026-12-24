package com.setupsworks.marunthagam.modules.reporting.web;

import java.time.LocalDate;

import com.setupsworks.marunthagam.modules.reporting.service.MsmePayablesService;
import com.setupsworks.marunthagam.modules.reporting.service.MsmePayablesService.Report;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** MSME payables (PTY-23, {@code party.outstanding.view}). Permission in the service; tenant from the token only. */
@RestController
@RequestMapping(path = "/api/v1/reports/msme-payables", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "MSME payables", description = "Open bills to micro and small suppliers against the legal payment limit.")
class MsmePayablesController {

    private final MsmePayablesService service;

    MsmePayablesController(MsmePayablesService service) {
        this.service = service;
    }

    @Operation(operationId = "getMsmePayables", summary = "Open bills to micro and small suppliers and their legal due date",
            description = "Legal due date = bill date + the supplier's agreed days (at most the tenant's limit) or the tenant's "
                    + "default. Worst first. Off until the tenant turns on party.msme_tracking_enabled.")
    @ApiResponse(responseCode = "200", description = "The bills, totals and notes")
    @ApiResponse(responseCode = "400", description = "REPORT_MSME_ASOF_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "422", description = "REPORT_MSME_OFF")
    @GetMapping
    Report msmePayables(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOf) {
        return service.report(asOf);
    }
}
