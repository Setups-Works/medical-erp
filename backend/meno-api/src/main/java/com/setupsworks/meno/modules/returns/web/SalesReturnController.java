package com.setupsworks.meno.modules.returns.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.meno.common.web.Versions;
import com.setupsworks.meno.modules.returns.service.SalesReturnService;
import com.setupsworks.meno.modules.returns.service.SalesReturnService.Filters;
import com.setupsworks.meno.modules.returns.service.SalesReturnService.ReturnDetail;
import com.setupsworks.meno.modules.returns.service.SalesReturnService.ReturnOptions;
import com.setupsworks.meno.modules.returns.service.SalesReturnService.ReturnPage;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Sales returns (RET-01, POS-12, /sales/returns), history only. Thin: validates the request, calls the service. The
 * permission is checked in the service; the tenant comes from the token only. Creating and posting a return and
 * exchange are not built yet.
 */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/sales-returns", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Sales returns", description = "Goods a customer brings back. Status: DRAFT, POSTED, CANCELLED. Only the "
        + "history exists so far: creating a return against an invoice, posting it (stock back only if saleable, "
        + "credit note, GST) and exchange are not built. Money and quantities are decimal text with 4 decimals.")
class SalesReturnController {

    private final SalesReturnService service;

    SalesReturnController(SalesReturnService service) {
        this.service = service;
    }

    @Operation(summary = "Sales returns (page envelope)",
            description = "Returns of every branch of the tenant, newest return date first, drafts included. "
                    + "Filters (all optional): q (return number, customer name or invoice number, 2+ characters), "
                    + "status (DRAFT, POSTED, CANCELLED, any case), partyId (a customer), branchId, reason (a code "
                    + "from /options), from / to (return date, yyyy-MM-dd, inclusive; from not after to). net is "
                    + "the return total after round-off. summary covers the whole filtered set: returnCount, "
                    + "netTotal (POSTED returns only) and draftCount. actions lists what can be done on the page "
                    + "(NEW_RETURN, EXCHANGE); none is built yet so each says available false with a reason. "
                    + "Needs returns.sales.view.")
    @ApiResponse(responseCode = "200", description = "One page of returns")
    @ApiResponse(responseCode = "400", description = "RETURNS_SALES_SEARCH_TOO_SHORT, RETURNS_SALES_STATUS_INVALID, "
            + "RETURNS_SALES_REASON_INVALID, RETURNS_SALES_DATE_RANGE_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "RETURNS_SALES_BRANCH_NOT_FOUND, "
            + "RETURNS_SALES_CUSTOMER_NOT_FOUND")
    @GetMapping
    ReturnPage list(@RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) @Size(max = 20) String status,
            @RequestParam(required = false) UUID partyId, @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @Size(max = 30) String reason,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") @Min(0) @Max(100_000) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(new Filters(q, status, partyId, branchId, reason, from, to), page, size);
    }

    @Operation(summary = "What the filters need",
            description = "The return reasons and the statuses. Needs returns.sales.view.")
    @ApiResponse(responseCode = "200", description = "Options")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/options")
    ReturnOptions options() {
        return service.options();
    }

    @Operation(summary = "One sales return with its lines",
            description = "ETag = the version. invoice is null when the return names no invoice. Needs "
                    + "returns.sales.view.")
    @ApiResponse(responseCode = "200", description = "The return")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "RETURNS_SALES_RETURN_NOT_FOUND (also another tenant's return)")
    @GetMapping("/{id}")
    ResponseEntity<ReturnDetail> get(@PathVariable UUID id) {
        ReturnDetail r = service.get(id);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(r.version())).body(r);
    }
}
