package com.setupsworks.marunthagam.modules.reporting.web;

import java.time.LocalDate;

import com.setupsworks.marunthagam.common.export.ReportDownload;
import com.setupsworks.marunthagam.modules.reporting.service.BranchDashboardService;
import com.setupsworks.marunthagam.modules.reporting.service.BranchDashboardService.BranchDashboard;
import com.setupsworks.marunthagam.modules.reporting.service.BranchReportExportService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.servlet.http.HttpServletResponse;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "Branch dashboard", description = "Branch-to-branch comparison and the consolidated total.")
class BranchDashboardController {

    private final BranchDashboardService service;
    private final BranchReportExportService exports;

    BranchDashboardController(BranchDashboardService service, BranchReportExportService exports) {
        this.service = service;
        this.exports = exports;
    }

    @Operation(operationId = "branchDashboard", summary = "Compare branches: sales, margin, stock and expiry",
            description = "Month to date when no dates are given. Only the branches the person works at. Needs "
                    + "reporting.branch.view.")
    @ApiResponse(responseCode = "200", description = "One row per branch and the total")
    @ApiResponse(responseCode = "400", description = "REPORTING_RANGE_INVALID, REPORTING_RANGE_TOO_LARGE")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping(path = "/api/v1/dashboard/branches", produces = MediaType.APPLICATION_JSON_VALUE)
    BranchDashboard get(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return service.get(from, to);
    }

    @Operation(operationId = "exportBranchComparison", summary = "Download the branch comparison as a CSV file",
            description = "The same dates as GET /api/v1/dashboard/branches. Needs reporting.branch.export; audited.")
    @ApiResponse(responseCode = "200", description = "The file, filename branch-comparison-yyyyMMdd.csv",
            content = @Content(mediaType = "text/csv", schema = @Schema(type = "string", format = "binary")))
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping(path = "/api/v1/reports/branches/export", produces = { "text/csv", MediaType.APPLICATION_JSON_VALUE })
    void export(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            HttpServletResponse response) {
        exports.branches(from, to, ReportDownload.sink(response));
    }
}
