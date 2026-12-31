package com.setupsworks.marunthagam.modules.reporting.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.export.ReportDownload;
import com.setupsworks.marunthagam.modules.reporting.service.SalesReportExportService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.constraints.NotNull;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * CSV downloads of the sales-side reports (RPT-02, RPT-14, RPT-15, RPT-16). Same filters as the report endpoints, no
 * paging. The file is written straight to the response in this request's thread (the tenant is a thread-local) after
 * the service has checked permission, filters and size, so an error is still a normal Problem Details answer.
 */
@RestController
@RequestMapping(path = "/api/v1/reports", produces = { "text/csv", MediaType.APPLICATION_JSON_VALUE })
@Tag(name = "Report exports", description = "Download a report as a CSV file.")
class SalesReportExportController {

    private final SalesReportExportService service;

    SalesReportExportController(SalesReportExportService service) {
        this.service = service;
    }

    @Operation(operationId = "exportSalesItems", summary = "Download the item-wise sales report as a CSV file",
            description = "The same filters as GET /api/v1/reports/sales/items (no paging): posted invoices only, "
                    + "biggest taxable value first. Needs reporting.sales.export; the download is audited. At most "
                    + "meno.reporting.export.max-rows rows.")
    @ApiResponse(responseCode = "200", description = "The file, filename sales-items-yyyyMMdd.csv",
            content = @Content(mediaType = "text/csv", schema = @Schema(type = "string", format = "binary")))
    @ApiResponse(responseCode = "400", description = "REPORTING_RANGE_INVALID, REPORTING_SEARCH_TOO_SHORT, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "422", description = "REPORTING_EXPORT_TOO_LARGE (narrow the filters)")
    @GetMapping("/sales/export/items")
    void salesItems(@RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String q, HttpServletResponse response) {
        service.salesItems(branchId, from, to, q, ReportDownload.sink(response));
    }

    @Operation(operationId = "exportDiscountItems", summary = "Download the discount report by medicine as a CSV file",
            description = "The same filters as GET /api/v1/reports/discounts/items (no paging). Needs "
                    + "reporting.discount.export; the download is audited.")
    @ApiResponse(responseCode = "200", description = "The file, filename discount-items-yyyyMMdd.csv",
            content = @Content(mediaType = "text/csv", schema = @Schema(type = "string", format = "binary")))
    @ApiResponse(responseCode = "400", description = "REPORTING_RANGE_INVALID, REPORTING_SEARCH_TOO_SHORT, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "422", description = "REPORTING_EXPORT_TOO_LARGE (narrow the filters)")
    @GetMapping("/discounts/export/items")
    void discountItems(@RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String q, HttpServletResponse response) {
        service.discountItems(branchId, from, to, q, ReportDownload.sink(response));
    }

    @Operation(operationId = "exportDiscountUsers", summary = "Download the discount report by user as a CSV file",
            description = "The same filters as GET /api/v1/reports/discounts/users (no paging). Needs "
                    + "reporting.discount.export; the download is audited.")
    @ApiResponse(responseCode = "200", description = "The file, filename discount-users-yyyyMMdd.csv",
            content = @Content(mediaType = "text/csv", schema = @Schema(type = "string", format = "binary")))
    @ApiResponse(responseCode = "400", description = "REPORTING_RANGE_INVALID, REPORTING_SEARCH_TOO_SHORT, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "422", description = "REPORTING_EXPORT_TOO_LARGE (narrow the filters)")
    @GetMapping("/discounts/export/users")
    void discountUsers(@RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String q, HttpServletResponse response) {
        service.discountUsers(branchId, from, to, q, ReportDownload.sink(response));
    }

    @Operation(operationId = "exportBatchSales", summary = "Download the batch-wise sales report as a CSV file",
            description = "The same filters as GET /api/v1/reports/sales/batches (no paging). Needs "
                    + "reporting.batch.export; the download is audited.")
    @ApiResponse(responseCode = "200", description = "The file, filename sales-batches-yyyyMMdd.csv",
            content = @Content(mediaType = "text/csv", schema = @Schema(type = "string", format = "binary")))
    @ApiResponse(responseCode = "400", description = "REPORTING_RANGE_INVALID, REPORTING_SEARCH_TOO_SHORT, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "422", description = "REPORTING_EXPORT_TOO_LARGE (narrow the filters)")
    @GetMapping("/sales/export/batches")
    void batches(@RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String q, HttpServletResponse response) {
        service.batches(branchId, from, to, q, ReportDownload.sink(response));
    }

    @Operation(operationId = "exportBatchRecipients", summary = "Download who received a batch as a CSV file (recall list)",
            description = "The same filters as GET /api/v1/reports/sales/batches/recipients (no paging). Needs "
                    + "reporting.batch.export; the download is audited.")
    @ApiResponse(responseCode = "200", description = "The file, filename batch-recipients-yyyyMMdd.csv",
            content = @Content(mediaType = "text/csv", schema = @Schema(type = "string", format = "binary")))
    @ApiResponse(responseCode = "400",
            description = "REPORTING_BATCH_NO_INVALID, REPORTING_RANGE_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "422", description = "REPORTING_EXPORT_TOO_LARGE (narrow the filters)")
    @GetMapping("/sales/export/batches/recipients")
    void batchRecipients(@RequestParam @NotNull UUID itemId, @RequestParam String batchNo,
            @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            HttpServletResponse response) {
        service.batchRecipients(itemId, batchNo, branchId, from, to, ReportDownload.sink(response));
    }
}
