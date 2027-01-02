package com.setupsworks.marunthagam.modules.inventory.web;

import java.time.YearMonth;
import java.util.UUID;

import com.setupsworks.marunthagam.common.export.ReportDownload;
import com.setupsworks.marunthagam.modules.inventory.dto.request.StockStatementEmailRequest;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockStatementPageResponse;
import com.setupsworks.marunthagam.modules.inventory.dto.response.StockStatementSentResponse;
import com.setupsworks.marunthagam.modules.inventory.service.StockStatementService;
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
import jakarta.validation.Valid;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Stock and sales statement per company (/wholesale/stock-sales-statement, WHS-17). */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/stock-statements", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Stock and sales statement", description = "Per company and medicine for a month: opening, purchase, purchase "
        + "return, sales, sales return, free, other movements and closing stock, replayed from the stock ledger. "
        + "Quantities are 4-decimal text.")
class StockStatementController {

    private final StockStatementService service;

    StockStatementController(StockStatementService service) {
        this.service = service;
    }

    @Operation(summary = "The statement for a month (page of medicines with totals)",
            description = "month yyyy-MM (default this month, never a later one: 400 INVENTORY_STATEMENT_MONTH_INVALID). "
                    + "A medicine is listed when it had stock at the start of the month or any movement in it, sorted by "
                    + "company (those without one last), then name. Sales are the units sold without the free units, "
                    + "which are in Free; Other movements is the net of adjustments, counts, transfers, vouchers and "
                    + "opening stock, so Closing is always the ledger's stock at the end of the month. manufacturerId "
                    + "limits to one company, branchId to one branch, q searches medicine name and code (2+ characters). "
                    + "totals cover the whole filtered set. Needs inventory.statement.view. Accept: text/csv returns every "
                    + "row of the filter as a file instead (no paging, audited, at most meno.reporting.export.max-rows "
                    + "rows, else 422 REPORTING_EXPORT_TOO_LARGE).")
    @ApiResponse(responseCode = "200", description = "One page of medicines and the totals, or the CSV file for Accept: text/csv",
            content = { @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = StockStatementPageResponse.class)),
                    @Content(mediaType = ReportDownload.CSV, schema = @Schema(type = "string", format = "binary")) })
    @ApiResponse(responseCode = "400", description = "INVENTORY_STATEMENT_MONTH_INVALID, INVENTORY_SEARCH_TOO_SHORT, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "INVENTORY_BRANCH_NOT_FOUND, INVENTORY_STATEMENT_COMPANY_NOT_FOUND (also another business's)")
    @ApiResponse(responseCode = "422", description = "REPORTING_EXPORT_TOO_LARGE (CSV only: narrow the filters)")
    @RequiresPermission("inventory.statement.view")
    @GetMapping(produces = { MediaType.APPLICATION_JSON_VALUE, ReportDownload.CSV })
    StockStatementPageResponse statement(@RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM") YearMonth month,
            @RequestParam(required = false) UUID branchId, @RequestParam(required = false) UUID manufacturerId,
            @RequestParam(required = false) @Size(max = 100) String q, @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size, HttpServletRequest request,
            HttpServletResponse response) {
        if (ReportDownload.wantsCsv(request)) {
            service.export(month, branchId, manufacturerId, q, ReportDownload.sink(response));
            return null; // the file is already written to the response
        }
        return service.statement(month, branchId, manufacturerId, q, page, size);
    }

    @Operation(summary = "Email the statement to a company",
            description = "Sends the month's statement of one company (the CSV file) to the email address on that company's "
                    + "master record, never to an address from the request. Needs inventory.statement.send and "
                    + "inventory.statement.view. branchId limits it to one branch. The send is audited.")
    @ApiResponse(responseCode = "200", description = "Sent")
    @ApiResponse(responseCode = "400", description = "INVENTORY_STATEMENT_MONTH_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "INVENTORY_STATEMENT_COMPANY_NOT_FOUND, INVENTORY_BRANCH_NOT_FOUND")
    @ApiResponse(responseCode = "422", description = "INVENTORY_STATEMENT_NO_EMAIL (the company has no email address), "
            + "INVENTORY_STATEMENT_EMAIL_OFF (no mail server is set up), REPORTING_EXPORT_TOO_LARGE")
    @RequiresPermission("inventory.statement.send")
    @PostMapping(path = "/email", consumes = MediaType.APPLICATION_JSON_VALUE)
    StockStatementSentResponse email(@Valid @RequestBody StockStatementEmailRequest r) {
        return service.send(r.month(), r.manufacturerId(), r.branchId());
    }

}
