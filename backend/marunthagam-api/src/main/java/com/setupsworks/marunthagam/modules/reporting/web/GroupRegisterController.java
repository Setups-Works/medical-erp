package com.setupsworks.marunthagam.modules.reporting.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.export.ReportDownload;
import com.setupsworks.marunthagam.modules.reporting.service.GroupRegisterService;
import com.setupsworks.marunthagam.modules.reporting.service.GroupRegisterService.GroupRegisterPage;
import com.setupsworks.marunthagam.modules.sales.api.SalesGroupRegister.Grouping;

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

/** Group register (RPT-22). Permission is checked in the service; tenant from the token. */
@RestController
@RequestMapping(path = "/api/v1/reports/groups", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Group register", description = "Net sales, profit and growth by group.")
class GroupRegisterController {

    private final GroupRegisterService service;

    GroupRegisterController(GroupRegisterService service) {
        this.service = service;
    }

    @Operation(summary = "Net sales, margin and growth by group, category, brand or manufacturer")
    @GetMapping
    GroupRegisterPage rows(@RequestParam Grouping by, @RequestParam(required = false) UUID branchId,
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(200) int size) {
        return service.rows(by, branchId, from, to, page, size);
    }

    @Operation(summary = "Download the group register (CSV)")
    @GetMapping(path = "/export", produces = "text/csv")
    void export(@RequestParam Grouping by, @RequestParam(required = false) UUID branchId,
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = ISO.DATE) LocalDate to, HttpServletResponse response) {
        service.export(by, branchId, from, to, ReportDownload.sink(response));
    }
}
