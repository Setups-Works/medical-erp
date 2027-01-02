package com.setupsworks.marunthagam.modules.inventory.web;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.export.ReportDownload;
import com.setupsworks.marunthagam.modules.inventory.dto.request.BatchStatusFilter;
import com.setupsworks.marunthagam.modules.inventory.dto.request.StockView;
import com.setupsworks.marunthagam.modules.inventory.dto.response.BatchStockPageResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.PickableBatchPageResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockBatchesResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockBranchResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockItemMovementPageResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockPageResponse;
import com.setupsworks.marunthagam.modules.inventory.service.InventoryReportExportService;
import com.setupsworks.marunthagam.modules.inventory.service.StockService;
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
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Stock overview (INV-10, RPT-04, {@code inventory.stock.view}). */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/stock", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Stock", description = "Current stock per medicine, its batches and its movement history.")
class StockController {

    private final StockService service;
    private final InventoryReportExportService exports;

    StockController(StockService service, InventoryReportExportService exports) {
        this.service = service;
        this.exports = exports;
    }

    @Operation(summary = "Stock per medicine (page envelope with totals)",
            description = "One line per medicine that has a batch, summed over its batches, by name. q searches name "
                    + "and code (2+ characters); branchId limits to one branch of the tenant; view is ALL, IN_STOCK, "
                    + "NEAR_EXPIRY or EXPIRED. totals cover the whole filtered set. Quantities and money are decimal "
                    + "text with 4 decimals. VALUATION: each batch at qty x its landed cost "
                    + "(falling back to its purchase rate), whatever the setting stock.valuation_method says; that method "
                    + "applies to the valuation report and the accounts. NEAR EXPIRY (to confirm): within the configured "
                    + "meno.inventory.near-expiry-days (default 90) of the expiry date, which is the last day of "
                    + "the expiry month; EXPIRED means before today. Accept: text/csv returns every row of the filter as a file "
                    + "instead (no paging, same permission, audited, at most meno.reporting.export.max-rows rows, "
                    + "else 422 REPORTING_EXPORT_TOO_LARGE).")
    @ApiResponse(responseCode = "200", description = "One page of stock lines and the totals, or the CSV file for Accept: text/csv",
            content = { @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = StockPageResponse.class)),
                    @Content(mediaType = ReportDownload.CSV, schema = @Schema(type = "string", format = "binary")) })
    @ApiResponse(responseCode = "422", description = "REPORTING_EXPORT_TOO_LARGE (CSV only: narrow the filters)")
    @ApiResponse(responseCode = "400", description = "INVENTORY_SEARCH_TOO_SHORT, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "INVENTORY_BRANCH_NOT_FOUND (also another tenant's branch)")
    @RequiresPermission("inventory.stock.view")
    @GetMapping(produces = { MediaType.APPLICATION_JSON_VALUE, ReportDownload.CSV })
    StockPageResponse listStock(@RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) UUID branchId, @RequestParam(defaultValue = "ALL") StockView view,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size, HttpServletRequest request,
            HttpServletResponse response) {
        if (ReportDownload.wantsCsv(request)) {
            exports.stock(q, branchId, view, ReportDownload.sink(response));
            return null; // the file is already written to the response
        }
        return service.list(q, branchId, view, page, size);
    }

    @Operation(summary = "Batch-wise stock over all medicines (page envelope with totals)",
            description = "Batch stock (INV-01): one line per batch with its medicine and branch, earliest expiry "
                    + "first. q searches medicine name, code and batch no (2+ characters); branchId limits to one "
                    + "branch; status is ACTIVE, BLOCKED or RECALLED; view works per batch: ALL (also batches with "
                    + "nothing on hand), IN_STOCK, NEAR_EXPIRY or EXPIRED (batches with stock). totals cover the whole "
                    + "filtered set. value = qty x landed cost (else purchase rate), null when neither is known "
                    + "(valuation rule unconfirmed). Quantities and money are decimal text with 4 decimals. Accept: text/csv returns every row of the filter as a file "
                    + "instead (no paging, same permission, audited, at most meno.reporting.export.max-rows rows, "
                    + "else 422 REPORTING_EXPORT_TOO_LARGE).")
    @ApiResponse(responseCode = "200", description = "One page of batches and the totals, or the CSV file for Accept: text/csv",
            content = { @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = BatchStockPageResponse.class)),
                    @Content(mediaType = ReportDownload.CSV, schema = @Schema(type = "string", format = "binary")) })
    @ApiResponse(responseCode = "422", description = "REPORTING_EXPORT_TOO_LARGE (CSV only: narrow the filters)")
    @ApiResponse(responseCode = "400", description = "INVENTORY_SEARCH_TOO_SHORT, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "INVENTORY_BRANCH_NOT_FOUND (also another tenant's branch)")
    @RequiresPermission("inventory.stock.view")
    @GetMapping(path = "/batches", produces = { MediaType.APPLICATION_JSON_VALUE, ReportDownload.CSV })
    BatchStockPageResponse listAllBatches(@RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) UUID branchId, @RequestParam(defaultValue = "ALL") StockView view,
            @RequestParam(required = false) BatchStatusFilter status,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size, HttpServletRequest request,
            HttpServletResponse response) {
        if (ReportDownload.wantsCsv(request)) {
            exports.batches(q, branchId, view, status, ReportDownload.sink(response));
            return null; // the file is already written to the response
        }
        return service.batchList(q, branchId, view, status, page, size);
    }

    @Operation(summary = "Branches for the stock filters",
            description = "The tenant's branches by name (id, code, name), for the branch filter of the stock screens.")
    @ApiResponse(responseCode = "200", description = "The branches")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @RequiresPermission("inventory.stock.view")
    @GetMapping("/branches")
    List<StockBranchResponse> listBranches() {
        return service.branches();
    }

    @Operation(summary = "Batch-wise stock of one medicine",
            description = "Batches with stock, earliest expiry first. includeEmpty=true also lists batches with "
                    + "nothing on hand. value = qty x landed cost (else purchase rate), null when neither is known "
                    + "(valuation rule unconfirmed). expiryState is EXPIRED, NEAR_EXPIRY or OK; daysToExpiry is "
                    + "negative once expired.")
    @ApiResponse(responseCode = "200", description = "The medicine and its batches")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "INVENTORY_ITEM_NOT_FOUND (also another tenant's medicine), "
            + "INVENTORY_BRANCH_NOT_FOUND")
    @RequiresPermission("inventory.stock.view")
    @GetMapping("/items/{itemId}/batches")
    StockBatchesResponse listBatches(@PathVariable UUID itemId, @RequestParam(required = false) UUID branchId,
            @RequestParam(defaultValue = "false") boolean includeEmpty) {
        return service.batches(itemId, branchId, includeEmpty);
    }

    @Operation(summary = "Batches to pick from when writing a stock adjustment (page envelope)",
            description = "Every batch of the tenant, with or without stock, by medicine name then expiry. q searches "
                    + "medicine name, code and batch number (2+ characters); branchId limits to one branch. "
                    + "expiredOnly=true keeps only batches whose expiry date is before today (server date) and that still "
                    + "have stock; q is then optional. Needs "
                    + "inventory.stock.view OR inventory.adjustment.create. qty is decimal text with 4 decimals.")
    @ApiResponse(responseCode = "200", description = "One page of batches")
    @ApiResponse(responseCode = "400", description = "INVENTORY_SEARCH_TOO_SHORT, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "INVENTORY_BRANCH_NOT_FOUND (also another tenant's branch)")
    @RequiresPermission({ "inventory.stock.view", "inventory.adjustment.create" })
    @GetMapping("/batches/pick")
    PickableBatchPageResponse pickBatches(@RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) UUID branchId,
            @RequestParam(defaultValue = "false") boolean expiredOnly,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.pickBatches(q, branchId, expiredOnly, page, size);
    }

    @Operation(summary = "Movement history of one medicine (page envelope)",
            description = "Ledger rows of all its batches, latest first. qtyChange is signed decimal text "
                    + "(negative = stock out).")
    @ApiResponse(responseCode = "200", description = "The medicine and one page of movements")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "INVENTORY_ITEM_NOT_FOUND (also another tenant's medicine), "
            + "INVENTORY_BRANCH_NOT_FOUND")
    @RequiresPermission("inventory.stock.view")
    @GetMapping("/items/{itemId}/movements")
    StockItemMovementPageResponse listMovements(@PathVariable UUID itemId, @RequestParam(required = false) UUID branchId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.movements(itemId, branchId, page, size);
    }
}
