package com.setupsworks.marunthagam.modules.inventory.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.export.ReportDownload;
import com.setupsworks.marunthagam.modules.inventory.dto.response.FastMovingPageResponse;
import com.setupsworks.marunthagam.modules.inventory.service.FastMovingService;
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

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Fast-moving stock (/inventory/fast-moving, ANX-02). */
@RestController
@RequestMapping(path = "/api/v1/stock/fast-moving", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Fast-moving stock", description = "ABC ranking of medicines and the stock flow.")
class FastMovingController {

    private final FastMovingService service;

    FastMovingController(FastMovingService service) {
        this.service = service;
    }

    @Operation(operationId = "listFastMovingStock", summary = "ABC ranking of medicines by what was consumed, with the stock flow",
            description = "Needs inventory.fastmoving.view; limited to the branches the person works at. Consumed = sales less sales returns in the period (from / to, default the last windowDays "
                    + "ending today, at most maxDays), ranked by by=VALUE (landed cost, default) or VOLUME. Class A while the share before the medicine is under aPercent, B under bPercent, else C. "
                    + "Rows carry sold quantity and value, share and cumulative share (percent, 1 decimal) and opening + in - out = closing quantity from the ledger; flow is the value of opening, in, out "
                    + "and closing over every medicine with movements. classes counts the medicines per class over the search. Accept: text/csv returns every row of the filter as a file.")
    @ApiResponse(responseCode = "200", description = "One page with the class totals and the flow card, or the CSV file for Accept: text/csv",
            content = { @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = FastMovingPageResponse.class)),
                    @Content(mediaType = ReportDownload.CSV, schema = @Schema(type = "string", format = "binary")) })
    @ApiResponse(responseCode = "400", description = "INVENTORY_ABC_CLASS_INVALID, INVENTORY_ABC_BASIS_INVALID, INVENTORY_ABC_PERIOD_INVALID, INVENTORY_SEARCH_TOO_SHORT")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "INVENTORY_BRANCH_NOT_FOUND (also a branch the person doesn't work at)")
    @ApiResponse(responseCode = "422", description = "REPORTING_EXPORT_TOO_LARGE (CSV only)")
    @RequiresPermission("inventory.fastmoving.view")
    @GetMapping(produces = { MediaType.APPLICATION_JSON_VALUE, ReportDownload.CSV })
    FastMovingPageResponse list(@RequestParam(required = false) UUID branchId, @RequestParam(required = false) String q, @RequestParam(name = "class", required = false) String abc,
            @RequestParam(required = false) String by, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to, @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size, HttpServletRequest request, HttpServletResponse response) {
        if (ReportDownload.wantsCsv(request)) {
            service.export(branchId, q, abc, by, from, to, ReportDownload.sink(response));
            return null;
        }
        return service.list(branchId, q, abc, by, from, to, page, size);
    }
}
