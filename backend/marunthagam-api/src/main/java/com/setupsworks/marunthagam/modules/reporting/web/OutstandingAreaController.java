package com.setupsworks.marunthagam.modules.reporting.web;

import java.time.LocalDate;

import com.setupsworks.marunthagam.common.export.ReportDownload;
import com.setupsworks.marunthagam.modules.reporting.service.OutstandingAreaService;
import com.setupsworks.marunthagam.modules.reporting.service.OutstandingAreaService.Grouping;
import com.setupsworks.marunthagam.modules.reporting.service.OutstandingAreaService.Groups;
import com.setupsworks.marunthagam.modules.reporting.service.OutstandingAreaService.Side;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.servlet.http.HttpServletResponse;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.format.annotation.DateTimeFormat.ISO;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Outstanding by area, route or salesman (RPT-17). Permission is checked in the service; tenant from the token. */
@RestController
@RequestMapping(path = "/api/v1/reports/outstanding", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Outstanding report", description = "Who owes what, grouped.")
class OutstandingAreaController {

    private final OutstandingAreaService service;

    OutstandingAreaController(OutstandingAreaService service) {
        this.service = service;
    }

    @Operation(summary = "Outstanding by area, route or salesman, with ageing")
    @GetMapping("/groups")
    Groups groups(@RequestParam(defaultValue = "RECEIVABLE") Side side, @RequestParam Grouping by,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate asOf) {
        return service.groups(side, by, asOf);
    }

    @Operation(summary = "Download the grouped outstanding (CSV)")
    @GetMapping(path = "/groups/export", produces = "text/csv")
    void export(@RequestParam(defaultValue = "RECEIVABLE") Side side, @RequestParam Grouping by,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate asOf,
            HttpServletResponse response) {
        service.export(side, by, asOf, ReportDownload.sink(response));
    }
}
