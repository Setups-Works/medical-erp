package com.setupsworks.marunthagam.modules.inventory.web;

import java.util.UUID;

import com.setupsworks.marunthagam.common.export.ReportDownload;
import com.setupsworks.marunthagam.modules.inventory.dto.request.LowStockView;
import com.setupsworks.marunthagam.modules.inventory.dto.response.LowStockPageResponse;
import com.setupsworks.marunthagam.modules.inventory.service.InventoryReportExportService;
import com.setupsworks.marunthagam.modules.inventory.service.LowStockService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Low stock (/inventory/low-stock, INV-06, {@code inventory.lowstock.view}). */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/stock/low-stock", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Low stock", description = "Medicines at or below their reorder level.")
class LowStockController {

    private final LowStockService service;
    private final InventoryReportExportService exports;

    LowStockController(LowStockService service, InventoryReportExportService exports) {
        this.service = service;
        this.exports = exports;
    }

    @Operation(summary = "Medicines at or below their reorder level (page envelope with a summary)",
            description = "One row per (branch, medicine) that HAS a reorder level (set with PUT "
                    + "/api/v1/stock/reorder-levels/{itemId}); medicines with no level never appear. onHandQty = the "
                    + "sum of the medicine's batch balances in that branch, 0 with no batches. state: OUT = nothing on "
                    + "hand, LOW = more than 0 and at most minQty, OK = above minQty (only with view=ALL). view: LOW "
                    + "(default) = low and out, OUT = out only, ALL = every medicine with a level. Emptiest first (out "
                    + "of stock, then by name). q searches name and code (2+ characters); branchId limits to one "
                    + "branch. summary counts every level matching q and branchId whatever the view. "
                    + "suggestedOrderQty (unconfirmed, the builder's rule, Prakalya to confirm; null for OK rows): "
                    + "max(0, maxQty - onHandQty) when a maximum is set (CALCULATIONS.md section 17; on order and "
                    + "reserved are not built), else reorderQty, else null. Quantities are 4-decimal text."
                    + " Accept: text/csv returns every row of the filter as a file "
                    + "instead (no paging, same permission, audited, at most meno.reporting.export.max-rows rows, "
                    + "else 422 REPORTING_EXPORT_TOO_LARGE).")
    @ApiResponse(responseCode = "200", description = "One page of reorder candidates and the summary, "
            + "or the CSV file for Accept: text/csv",
            content = { @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = LowStockPageResponse.class)),
                    @Content(mediaType = ReportDownload.CSV, schema = @Schema(type = "string", format = "binary")) })
    @ApiResponse(responseCode = "422", description = "REPORTING_EXPORT_TOO_LARGE (CSV only: narrow the filters)")
    @ApiResponse(responseCode = "400", description = "INVENTORY_SEARCH_TOO_SHORT, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "INVENTORY_BRANCH_NOT_FOUND (also another tenant's branch)")
    @RequiresPermission("inventory.lowstock.view")
    @GetMapping(produces = { MediaType.APPLICATION_JSON_VALUE, ReportDownload.CSV })
    LowStockPageResponse listLowStock(@RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) UUID branchId, @RequestParam(defaultValue = "LOW") LowStockView view,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size, HttpServletRequest request,
            HttpServletResponse response) {
        if (ReportDownload.wantsCsv(request)) {
            exports.lowStock(q, branchId, view, ReportDownload.sink(response));
            return null; // the file is already written to the response
        }
        return service.list(q, branchId, view, page, size);
    }
}
