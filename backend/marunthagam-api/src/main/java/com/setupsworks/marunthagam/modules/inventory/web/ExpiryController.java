package com.setupsworks.marunthagam.modules.inventory.web;

import java.util.UUID;

import com.setupsworks.marunthagam.common.export.ReportDownload;
import com.setupsworks.marunthagam.modules.inventory.dto.response.ExpiryPageResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.ExpirySupplierPageResponse;
import com.setupsworks.marunthagam.modules.inventory.service.ExpiryService;
import com.setupsworks.marunthagam.modules.inventory.service.InventoryReportExportService;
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

/** Expiry dashboard (/inventory/expiry, INV-05, {@code inventory.stock.view}). */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/stock/expiry", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Expiry dashboard", description = "Batches with stock that are expired or about to expire.")
class ExpiryController {

    private final ExpiryService service;
    private final InventoryReportExportService exports;

    ExpiryController(ExpiryService service, InventoryReportExportService exports) {
        this.service = service;
        this.exports = exports;
    }

    @Operation(summary = "Batches expiring soon or already expired (page envelope with a tab summary)",
            description = "window is one of the configured windows (meno.inventory.expiry-windows-days, default 30, "
                    + "60, 90; sent back in 'windows' so the UI never hard-codes them) or EXPIRED; default is the "
                    + "smallest window. A window of N days lists batches with stock and 0 to N days left, so it is "
                    + "CUMULATIVE (60 includes the 30 batches). EXPIRED lists batches with stock whose expiry date is "
                    + "before today (Asia/Kolkata calendar day). Earliest expiry first. q searches medicine name, code "
                    + "and batch number (2+ characters); branchId limits to one branch. summary has one entry per "
                    + "window and EXPIRED (batch count, quantity, value) for the same branch and search filters. "
                    + "Quantities and money are decimal text with 4 decimals; value = qty x landed cost (else "
                    + "purchase rate), null when neither is known (unconfirmed valuation rule). actions lists "
                    + "RETURN_TO_SUPPLIER, DISCOUNT and TRANSFER, all available=false with the reason: the modules "
                    + "they need are not built. These rules are the builder's, Prakalya to confirm. Accept: text/csv "
                    + "returns every row of the filter as a file (no paging, same permission, audited, at most "
                    + "meno.reporting.export.max-rows rows, else 422 REPORTING_EXPORT_TOO_LARGE).")
    @ApiResponse(responseCode = "200", description = "One page of batches, the windows, the summary and the actions "
            + "(JSON), or the file expiry-report CSV for Accept: text/csv",
            content = { @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ExpiryPageResponse.class)),
                    @Content(mediaType = ReportDownload.CSV, schema = @Schema(type = "string", format = "binary")) })
    @ApiResponse(responseCode = "400", description = "INVENTORY_EXPIRY_WINDOW_INVALID, INVENTORY_SEARCH_TOO_SHORT, "
            + "field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "INVENTORY_BRANCH_NOT_FOUND (also another tenant's branch)")
    @RequiresPermission("inventory.stock.view")
    @GetMapping(produces = { MediaType.APPLICATION_JSON_VALUE, ReportDownload.CSV })
    ExpiryPageResponse listExpiry(@RequestParam(required = false) @Size(max = 10) String window,
            @RequestParam(required = false) UUID branchId, @RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size, HttpServletRequest request,
            HttpServletResponse response) {
        if (ReportDownload.wantsCsv(request)) {
            exports.expiry(window, branchId, q, ReportDownload.sink(response));
            return null; // the file is already written to the response
        }
        return service.get(window, branchId, q, page, size);
    }

    @Operation(summary = "Expiring and expired stock grouped by supplier, for returns (page envelope)",
            description = "RPT-05. Same window semantics as GET /api/v1/stock/expiry (cumulative; EXPIRED = before "
                    + "today); branchId limits to one branch. One row per supplier with the number of batches, the "
                    + "quantity and the value (null when no cost is known). A batch belongs to a supplier only when "
                    + "every inbound movement that says where it came from (purchase, opening stock, transfer in) is "
                    + "a purchase invoice of that ONE supplier; every other batch is in the row with a null "
                    + "supplierId (no single supplier), so stock is never returned to the wrong party. This is the "
                    + "builder's choice, Prakalya to confirm. Accept: text/csv returns every row as a file (empty "
                    + "Supplier cell = no single supplier; same permission, audited).")
    @ApiResponse(responseCode = "200", description = "One page of suppliers with their expiring stock, or the CSV file",
            content = { @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
                    schema = @Schema(implementation = ExpirySupplierPageResponse.class)),
                    @Content(mediaType = ReportDownload.CSV, schema = @Schema(type = "string", format = "binary")) })
    @ApiResponse(responseCode = "400", description = "INVENTORY_EXPIRY_WINDOW_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "INVENTORY_BRANCH_NOT_FOUND (also another tenant's branch)")
    @ApiResponse(responseCode = "422", description = "REPORTING_EXPORT_TOO_LARGE (CSV only)")
    @RequiresPermission("inventory.stock.view")
    @GetMapping(path = "/suppliers", produces = { MediaType.APPLICATION_JSON_VALUE, ReportDownload.CSV })
    ExpirySupplierPageResponse listExpiryBySupplier(@RequestParam(required = false) @Size(max = 10) String window,
            @RequestParam(required = false) UUID branchId, @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size, HttpServletRequest request,
            HttpServletResponse response) {
        if (ReportDownload.wantsCsv(request)) {
            exports.expirySuppliers(window, branchId, ReportDownload.sink(response));
            return null; // the file is already written to the response
        }
        return service.suppliers(window, branchId, page, size);
    }
}
