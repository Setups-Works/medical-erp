package com.setupsworks.marunthagam.modules.reporting.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.export.ReportDownload;
import com.setupsworks.marunthagam.modules.reporting.service.SalesRegisterReportService;
import com.setupsworks.marunthagam.modules.reporting.service.SalesRegisterReportService.BillPage;
import com.setupsworks.marunthagam.modules.reporting.service.SalesRegisterReportService.GroupPage;
import com.setupsworks.marunthagam.modules.reporting.service.SalesRegisterReportService.ReturnPage;
import com.setupsworks.marunthagam.modules.reporting.service.SalesRegisterReportService.ShiftPage;
import com.setupsworks.marunthagam.modules.reporting.service.SalesRegisterReportService.Trend;
import com.setupsworks.marunthagam.modules.sales.api.SalesRegister.Grouping;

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

/** Sales registers and trends (RPT-02, ANX-06, ANX-07). Permission is checked in the service; tenant from the token. */
@RestController
@RequestMapping(path = "/api/v1/reports/sales", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Sales reports", description = "How sales went: item-wise first.")
class SalesRegisterController {

    private final SalesRegisterReportService service;

    SalesRegisterController(SalesRegisterReportService service) {
        this.service = service;
    }

    @Operation(summary = "Sales summed by day, month, customer, doctor, user or branch")
    @GetMapping("/register")
    GroupPage groups(@RequestParam Grouping by, @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate to,
            @RequestParam(required = false) String q, @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(200) int size) {
        return service.groups(by, branchId, from, to, q, page, size);
    }

    @Operation(summary = "Bill-wise sales register")
    @GetMapping("/bills")
    BillPage bills(@RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate to,
            @RequestParam(required = false) String q, @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(200) int size) {
        return service.bills(branchId, from, to, q, page, size);
    }

    @Operation(summary = "POS register, counter shift by counter shift")
    @GetMapping("/shifts")
    ShiftPage shifts(@RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(200) int size) {
        return service.shifts(branchId, from, to, page, size);
    }

    @Operation(summary = "Sales-return register (posted credit notes)")
    @GetMapping("/returns")
    ReturnPage returns(@RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate to,
            @RequestParam(required = false) String q, @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(200) int size) {
        return service.returns(branchId, from, to, q, page, size);
    }

    @Operation(summary = "Monthly sales, money collected and purchases")
    @GetMapping("/trends")
    Trend trends(@RequestParam(defaultValue = "12") int months) {
        return service.trend(months);
    }

    @Operation(summary = "Download the grouped sales register (CSV)")
    @GetMapping(path = "/export/register", produces = "text/csv")
    void exportGroups(@RequestParam Grouping by, @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate to,
            @RequestParam(required = false) String q, HttpServletResponse response) {
        service.exportGroups(by, branchId, from, to, q, ReportDownload.sink(response));
    }

    @Operation(summary = "Download the bill-wise register (CSV)")
    @GetMapping(path = "/export/bills", produces = "text/csv")
    void exportBills(@RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate to,
            @RequestParam(required = false) String q, HttpServletResponse response) {
        service.exportBills(branchId, from, to, q, ReportDownload.sink(response));
    }

    @Operation(summary = "Download the POS shift register (CSV)")
    @GetMapping(path = "/export/shifts", produces = "text/csv")
    void exportShifts(@RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate to,
            HttpServletResponse response) {
        service.exportShifts(branchId, from, to, ReportDownload.sink(response));
    }

    @Operation(summary = "Download the sales-return register (CSV)")
    @GetMapping(path = "/export/returns", produces = "text/csv")
    void exportReturns(@RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = ISO.DATE) LocalDate to,
            @RequestParam(required = false) String q, HttpServletResponse response) {
        service.exportReturns(branchId, from, to, q, ReportDownload.sink(response));
    }
}
