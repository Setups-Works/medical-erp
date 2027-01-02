package com.setupsworks.marunthagam.modules.inventory.web;

import java.util.UUID;

import com.setupsworks.marunthagam.common.export.ReportDownload;
import com.setupsworks.marunthagam.modules.inventory.dto.response.AgingPageResponse;
import com.setupsworks.marunthagam.modules.inventory.service.AgingService;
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

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Stock aging (/inventory/aging, INV-16). */
@RestController
@RequestMapping(path = "/api/v1/stock/aging", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Stock aging", description = "Stock on hand by inward date or by expiry bucket.")
class AgingController {

    private final AgingService service;

    AgingController(AgingService service) {
        this.service = service;
    }

    @Operation(operationId = "listStockAging", summary = "Stock on hand by age bucket, per medicine",
            description = "Needs inventory.aging.view; limited to the branches the person works at. basis=INWARD (default) buckets batches by days since they were received, "
                    + "basis=EXPIRY by days to expiry with an Expired bucket first; the bucket edges are configuration (meno.inventory.aging.*) and come back as labels in buckets. "
                    + "Rows are per medicine, largest value first, with the quantity and value in each bucket that holds stock (cells, by bucket index); buckets totals every bucket over "
                    + "the filter. value = quantity x landed cost, 2 decimals. Recalled batches and empty balances are left out. Accept: text/csv returns every row as a file.")
    @ApiResponse(responseCode = "200", description = "One page with the bucket totals, or the CSV file for Accept: text/csv",
            content = { @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = AgingPageResponse.class)),
                    @Content(mediaType = ReportDownload.CSV, schema = @Schema(type = "string", format = "binary")) })
    @ApiResponse(responseCode = "400", description = "INVENTORY_AGING_BASIS_INVALID, INVENTORY_SEARCH_TOO_SHORT")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "INVENTORY_BRANCH_NOT_FOUND (also a branch the person doesn't work at)")
    @ApiResponse(responseCode = "422", description = "REPORTING_EXPORT_TOO_LARGE (CSV only)")
    @RequiresPermission("inventory.aging.view")
    @GetMapping(produces = { MediaType.APPLICATION_JSON_VALUE, ReportDownload.CSV })
    AgingPageResponse list(@RequestParam(required = false) UUID branchId, @RequestParam(required = false) String q, @RequestParam(required = false) String basis,
            @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size, HttpServletRequest request, HttpServletResponse response) {
        if (ReportDownload.wantsCsv(request)) {
            service.export(branchId, q, basis, ReportDownload.sink(response));
            return null;
        }
        return service.list(branchId, q, basis, page, size);
    }
}
