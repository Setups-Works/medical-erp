package com.setupsworks.meno.modules.returns.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.meno.common.web.Versions;
import com.setupsworks.meno.modules.returns.service.PurchaseReturnService;
import com.setupsworks.meno.modules.returns.service.PurchaseReturnService.Filters;
import com.setupsworks.meno.modules.returns.service.PurchaseReturnService.ReturnDetail;
import com.setupsworks.meno.modules.returns.service.PurchaseReturnService.ReturnOptions;
import com.setupsworks.meno.modules.returns.service.PurchaseReturnService.ReturnPage;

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
 * Purchase returns to suppliers (RET-03), history only: /purchase/returns?supplier=[id]. Thin: validates the request,
 * calls the service, maps nothing (the service returns the response records). Permissions are checked in the service;
 * the tenant comes from the token only. Posting a return is not built yet.
 */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/purchase-returns", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Purchase returns", description = "Goods returned to a supplier, with the debit note: the history. A return "
        + "is batch-wise (each line names the batch the stock leaves) and keeps the original rate and GST. Status: "
        + "DRAFT, POSTED, CANCELLED. Money is decimal text with 4 decimals, quantities decimal text with 3. Reading "
        + "only: posting a return is not built yet.")
class PurchaseReturnController {

    private final PurchaseReturnService service;

    PurchaseReturnController(PurchaseReturnService service) {
        this.service = service;
    }

    @Operation(summary = "Purchase returns (page envelope)",
            description = "Returns of every branch of the tenant, newest first. Filters (all optional): status "
                    + "(DRAFT, POSTED, CANCELLED), supplierId, branchId, reason (a code from /options), q (return "
                    + "number or supplier name, 2+ characters), from / to (return date, inclusive). Needs "
                    + "returns.purchase.view.")
    @ApiResponse(responseCode = "200", description = "One page of returns")
    @ApiResponse(responseCode = "400", description = "RETURNS_SEARCH_TOO_SHORT, RETURNS_STATUS_INVALID, "
            + "RETURNS_REASON_INVALID, RETURNS_DATE_RANGE_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    ReturnPage list(@RequestParam(required = false) @Size(max = 20) String status,
            @RequestParam(required = false) UUID supplierId, @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @Size(max = 30) String reason,
            @RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") @Min(0) @Max(100_000) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(200) int size) {
        return service.list(new Filters(status, supplierId, branchId, reason, q, from, to), page, size);
    }

    @Operation(summary = "What the history screen needs",
            description = "The return reasons and the statuses, for the filters. Needs returns.purchase.view.")
    @ApiResponse(responseCode = "200", description = "Options")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/options")
    ReturnOptions options() {
        return service.options();
    }

    @Operation(summary = "One purchase return with its lines",
            description = "ETag = the version. Needs returns.purchase.view.")
    @ApiResponse(responseCode = "200", description = "The return")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "RETURNS_PURCHASE_RETURN_NOT_FOUND (also another tenant's return)")
    @GetMapping("/{id}")
    ResponseEntity<ReturnDetail> get(@PathVariable UUID id) {
        ReturnDetail r = service.get(id);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(r.version())).body(r);
    }
}
