package com.setupsworks.marunthagam.modules.inventory.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.export.ReportDownload;
import com.setupsworks.marunthagam.modules.inventory.dto.request.ValuationGroup;
import com.setupsworks.marunthagam.modules.inventory.dto.response.ValuationPageResponse;
import com.setupsworks.marunthagam.modules.inventory.service.InventoryReportExportService;
import com.setupsworks.marunthagam.modules.inventory.service.ValuationService;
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

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Stock valuation (/inventory/valuation, INV-10, {@code inventory.valuation.view}). */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/stock/valuation", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Stock valuation", description = "Value of the stock as on a date, by branch or by medicine.")
class ValuationController {

    private final ValuationService service;
    private final InventoryReportExportService exports;

    ValuationController(ValuationService service, InventoryReportExportService exports) {
        this.service = service;
        this.exports = exports;
    }

    @Operation(summary = "Stock value as on a date (page of groups with totals)",
            description = "asOn (yyyy-MM-dd, default today, never in the future: 400 INVENTORY_AS_ON_DATE_INVALID). "
                    + "The quantity of a batch on that date is the sum of its ledger movements up to the end of that "
                    + "day (Asia/Kolkata); batches with nothing on hand then, or created later, are left out. method "
                    + "is the setting stock.valuation_method: BATCH_COST (each batch at its landed cost, else its purchase "
                    + "rate), WEIGHTED_AVERAGE (per medicine and branch, moved by goods coming in) or FIFO (what is left is "
                    + "the newest that came in). A batch with no cost is valued 0 and counted in missingCostBatches, so "
                    + "the total is flagged as incomplete. groupBy BRANCH (default) or MEDICINE; q searches medicine name and code (2+ "
                    + "characters); branchId limits to one branch. totals cover the whole filtered set. Quantities "
                    + "and money are 4-decimal text. Accept: text/csv returns every row of the filter as a file "
                    + "instead (no paging, same permission, audited, at most meno.reporting.export.max-rows rows, "
                    + "else 422 REPORTING_EXPORT_TOO_LARGE).")
    @ApiResponse(responseCode = "200", description = "One page of groups and the totals, or the CSV file for Accept: text/csv",
            content = { @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ValuationPageResponse.class)),
                    @Content(mediaType = ReportDownload.CSV, schema = @Schema(type = "string", format = "binary")) })
    @ApiResponse(responseCode = "422", description = "REPORTING_EXPORT_TOO_LARGE (CSV only: narrow the filters)")
    @ApiResponse(responseCode = "400", description = "INVENTORY_AS_ON_DATE_INVALID, INVENTORY_SEARCH_TOO_SHORT, field "
            + "errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "INVENTORY_BRANCH_NOT_FOUND (also another tenant's branch)")
    @RequiresPermission("inventory.valuation.view")
    @GetMapping(produces = { MediaType.APPLICATION_JSON_VALUE, ReportDownload.CSV })
    ValuationPageResponse valuation(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOn,
            @RequestParam(required = false) UUID branchId,
            @RequestParam(defaultValue = "BRANCH") ValuationGroup groupBy,
            @RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size, HttpServletRequest request,
            HttpServletResponse response) {
        if (ReportDownload.wantsCsv(request)) {
            exports.valuation(asOn, branchId, groupBy, q, ReportDownload.sink(response));
            return null; // the file is already written to the response
        }
        return service.valuation(asOn, branchId, groupBy, q, page, size);
    }
}
