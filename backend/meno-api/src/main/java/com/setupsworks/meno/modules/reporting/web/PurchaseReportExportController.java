package com.setupsworks.meno.modules.reporting.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.meno.modules.reporting.service.PurchaseReportExportService;
import com.setupsworks.meno.modules.reporting.service.ReportExporter.Sink;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.servlet.http.HttpServletResponse;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * CSV downloads of the purchase reports (RPT-03 / RPT-16, {@code reporting.purchase.export}). Same filters as the
 * report endpoints, no paging. The file is written straight to the response in this request's thread (the tenant is
 * a thread-local) after the service has checked permission, filters and size, so an error is still a normal Problem
 * Details answer.
 */
@RestController
@RequestMapping(path = "/api/v1/reports/purchase/export", produces = { "text/csv", MediaType.APPLICATION_JSON_VALUE })
@Tag(name = "Report exports", description = "Download a report as a CSV file.")
class PurchaseReportExportController {

    private final PurchaseReportExportService service;

    PurchaseReportExportController(PurchaseReportExportService service) {
        this.service = service;
    }

    @Operation(operationId = "exportPurchaseInvoices", summary = "Download the purchase invoices as a CSV file",
            description = "The same filters as GET /api/v1/reports/purchase (no paging): drafts never show, reversed "
                    + "invoices are listed. UTF-8 with a byte-order mark so Excel opens it; money is exact decimal "
                    + "text (4 dp); a text cell starting with = + - @ gets a leading apostrophe. Newest first. "
                    + "Needs reporting.purchase.export; the download is audited. At most meno.reporting.export.max-rows rows.")
    @ApiResponse(responseCode = "200", description = "The file, filename purchase-invoices-yyyyMMdd.csv",
            content = @Content(mediaType = "text/csv", schema = @Schema(type = "string", format = "binary")))
    @ApiResponse(responseCode = "400",
            description = "REPORTING_RANGE_INVALID, REPORTING_STATUS_INVALID, REPORTING_SEARCH_TOO_SHORT, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "422", description = "REPORTING_EXPORT_TOO_LARGE (narrow the filters)")
    @GetMapping("/invoices")
    void invoices(@RequestParam(required = false) UUID supplierId, @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String status, @RequestParam(required = false) String q,
            HttpServletResponse response) {
        service.invoices(supplierId, branchId, from, to, status, q, sink(response));
    }

    @Operation(operationId = "exportPurchaseItems", summary = "Download the purchase report by medicine as a CSV file",
            description = "The same filters as GET /api/v1/reports/purchase/items (no paging): posted invoices only, "
                    + "biggest taxable amount first. Needs reporting.purchase.export; the download is audited.")
    @ApiResponse(responseCode = "200", description = "The file, filename purchase-items-yyyyMMdd.csv",
            content = @Content(mediaType = "text/csv", schema = @Schema(type = "string", format = "binary")))
    @ApiResponse(responseCode = "400", description = "REPORTING_RANGE_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "422", description = "REPORTING_EXPORT_TOO_LARGE (narrow the filters)")
    @GetMapping("/items")
    void items(@RequestParam(required = false) UUID supplierId, @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            HttpServletResponse response) {
        service.items(supplierId, branchId, from, to, sink(response));
    }

    @Operation(operationId = "exportPurchaseSuppliers", summary = "Download the purchase report by supplier as a CSV file",
            description = "The same filters as GET /api/v1/reports/purchase/suppliers (no paging): posted invoices "
                    + "only, biggest grand total first. Needs reporting.purchase.export; the download is audited.")
    @ApiResponse(responseCode = "200", description = "The file, filename purchase-suppliers-yyyyMMdd.csv",
            content = @Content(mediaType = "text/csv", schema = @Schema(type = "string", format = "binary")))
    @ApiResponse(responseCode = "400", description = "REPORTING_RANGE_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "422", description = "REPORTING_EXPORT_TOO_LARGE (narrow the filters)")
    @GetMapping("/suppliers")
    void suppliers(@RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            HttpServletResponse response) {
        service.suppliers(branchId, from, to, sink(response));
    }

    /** Headers are set only when the service opens the sink, i.e. after every check passed. */
    private static Sink sink(HttpServletResponse response) {
        return (filename, contentType) -> {
            response.setContentType(contentType);
            response.setHeader(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"");
            response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
            return response.getOutputStream();
        };
    }
}
