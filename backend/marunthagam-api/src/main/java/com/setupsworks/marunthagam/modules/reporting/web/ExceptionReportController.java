package com.setupsworks.marunthagam.modules.reporting.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.export.ReportDownload;
import com.setupsworks.marunthagam.modules.reporting.service.ExceptionReportService;
import com.setupsworks.marunthagam.modules.reporting.service.ExceptionReportService.DayPage;
import com.setupsworks.marunthagam.modules.reporting.service.ExceptionReportService.ExceptionPage;
import com.setupsworks.marunthagam.modules.sales.api.SalesExceptions.Kind;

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

/** Exception report (RPT-18). Permission is checked in the service; tenant from the token. */
@RestController
@RequestMapping(path = "/api/v1/reports/exceptions", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Exception report", description = "Bills that need a second look.")
class ExceptionReportController {

    private final ExceptionReportService service;

    ExceptionReportController(ExceptionReportService service) {
        this.service = service;
    }

    @Operation(summary = "Exceptions, newest first")
    @GetMapping
    ExceptionPage list(@RequestParam(required = false) Kind kind, @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(200) int size) {
        return service.list(kind, branchId, from, to, page, size);
    }

    @Operation(summary = "Exceptions counted by user and day")
    @GetMapping("/by-user")
    DayPage byUser(@RequestParam(required = false) Kind kind, @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(200) int size) {
        return service.byUserAndDay(kind, branchId, from, to, page, size);
    }

    @Operation(summary = "Download the exception report (CSV)")
    @GetMapping(path = "/export", produces = "text/csv")
    void export(@RequestParam(required = false) Kind kind, @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate to,
            HttpServletResponse response) {
        service.export(kind, branchId, from, to, ReportDownload.sink(response));
    }
}
