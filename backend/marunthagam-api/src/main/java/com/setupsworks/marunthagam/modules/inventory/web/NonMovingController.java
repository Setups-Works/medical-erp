package com.setupsworks.marunthagam.modules.inventory.web;

import java.util.UUID;

import com.setupsworks.marunthagam.common.export.ReportDownload;
import com.setupsworks.marunthagam.modules.inventory.dto.response.NonMovingPageResponse;
import com.setupsworks.marunthagam.modules.inventory.service.NonMovingService;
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

/** Dead / slow-moving stock (/inventory/non-moving, INV-13). */
@RestController
@RequestMapping(path = "/api/v1/stock/non-moving", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Non-moving stock", description = "Stock that is not selling, with what it cost.")
class NonMovingController {

    private final NonMovingService service;

    NonMovingController(NonMovingService service) {
        this.service = service;
    }

    @Operation(operationId = "listNonMovingStock", summary = "Dead and slow-moving stock, worst value first",
            description = "Needs inventory.nonmoving.view; rows are limited to the branches the person works at. DEAD: no sale for deadDays (never sold counts) and held at least that long. "
                    + "SLOW: at the rate of the last slowWindowDays the stock would last longer than coverDays. deadDays (30 to 1095) and coverDays (30 to 3650) override the configured defaults. "
                    + "value = quantity x landed cost, 2 decimals. dead / slow give the count and value of each class over the other filters. Accept: text/csv returns every row of the filter as a file (same permission, audited, row cap).")
    @ApiResponse(responseCode = "200", description = "One page with the class totals, or the CSV file for Accept: text/csv",
            content = { @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = NonMovingPageResponse.class)),
                    @Content(mediaType = ReportDownload.CSV, schema = @Schema(type = "string", format = "binary")) })
    @ApiResponse(responseCode = "400", description = "INVENTORY_NONMOVING_CLASS_INVALID, INVENTORY_NONMOVING_THRESHOLD_INVALID, INVENTORY_SEARCH_TOO_SHORT")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "INVENTORY_BRANCH_NOT_FOUND (also a branch the person doesn't work at)")
    @ApiResponse(responseCode = "422", description = "REPORTING_EXPORT_TOO_LARGE (CSV only)")
    @RequiresPermission("inventory.nonmoving.view")
    @GetMapping(produces = { MediaType.APPLICATION_JSON_VALUE, ReportDownload.CSV })
    NonMovingPageResponse list(@RequestParam(required = false) UUID branchId, @RequestParam(required = false) String q, @RequestParam(name = "class", required = false) String classification,
            @RequestParam(required = false) Integer deadDays, @RequestParam(required = false) Integer coverDays, @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size, HttpServletRequest request, HttpServletResponse response) {
        if (ReportDownload.wantsCsv(request)) {
            service.export(branchId, q, classification, deadDays, coverDays, ReportDownload.sink(response));
            return null;
        }
        return service.list(branchId, q, classification, deadDays, coverDays, page, size);
    }
}
