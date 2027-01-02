package com.setupsworks.marunthagam.modules.purchase.web;

import java.net.URI;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.purchase.dto.request.GrnCheckScanRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.response.GrnCheckDetailResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.GrnCheckPageResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.GrnCheckScanResultResponse;
import com.setupsworks.marunthagam.modules.purchase.service.GrnCheckService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Size;
import jakarta.validation.Valid;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** GRN check-in (WHS-19). Thin: validates, calls the service. Permissions are checked here. */
@RestController
@RequestMapping(path = "/api/v1/grn-checks", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "GRN checks", description = "Scan every medicine and batch of a goods received note and say which "
        + "rack it goes on. Status: OPEN, COMPLETED. Row outcome: MATCH, SHORT, OVER, UNEXPECTED. Quantities "
        + "are decimal text with 3 decimals.")
@RequiresPermission("purchase.grn-check.view")
class GrnCheckController {

    private final GrnCheckService service;

    GrnCheckController(GrnCheckService service) {
        this.service = service;
    }

    @Operation(summary = "GRN checks, newest first",
            description = "Optional status filter (OPEN or COMPLETED). Needs purchase.grn-check.view.")
    @ApiResponse(responseCode = "200", description = "The checks")
    @ApiResponse(responseCode = "400", description = "PURCHASE_GRN_CHECK_STATUS_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    GrnCheckPageResponse list(@RequestParam(required = false) @Size(max = 20) String status) {
        return service.list(status);
    }

    @Operation(summary = "One check with its rows (expected vs scanned) and scans",
            description = "ETag = the version; send it in If-Match to complete. Needs purchase.grn-check.view.")
    @ApiResponse(responseCode = "200", description = "The check")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PURCHASE_GRN_CHECK_NOT_FOUND (also another tenant's check)")
    @GetMapping("/{id}")
    ResponseEntity<GrnCheckDetailResponse> get(@PathVariable UUID id) {
        return ok(service.get(id));
    }

    @Operation(summary = "The check of a goods received note",
            description = "404 PURCHASE_GRN_CHECK_NOT_FOUND when nobody has started one. Needs purchase.grn-check.view.")
    @ApiResponse(responseCode = "200", description = "The check")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PURCHASE_GRN_CHECK_NOT_FOUND")
    @GetMapping("/by-receipt/{receiptId}")
    ResponseEntity<GrnCheckDetailResponse> byReceipt(@PathVariable UUID receiptId) {
        return ok(service.forReceipt(receiptId));
    }

    @Operation(summary = "Start checking a goods received note",
            description = "Opens the check; if one is already open it is returned, so several checkers share it. The "
                    + "GRN must not be cancelled and at a branch the person works at. Needs purchase.grn-check.manage.")
    @ApiResponse(responseCode = "201", description = "Started; Location and ETag set")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PURCHASE_GRN_NOT_FOUND (also another tenant's GRN)")
    @ApiResponse(responseCode = "422", description = "PURCHASE_GRN_CHECK_NOT_OPEN, PURCHASE_GRN_CHECK_BRANCH_INVALID")
    @RequiresPermission("purchase.grn-check.manage")
    @PostMapping(path = "/by-receipt/{receiptId}")
    ResponseEntity<GrnCheckDetailResponse> start(@PathVariable UUID receiptId) {
        GrnCheckDetailResponse d = service.start(receiptId);
        return ResponseEntity.status(HttpStatus.CREATED).location(URI.create("/api/v1/grn-checks/" + d.id()))
                .header(HttpHeaders.ETAG, Versions.etag(d.version())).body(d);
    }

    @Operation(summary = "Scan one medicine and batch",
            description = "The code is a barcode or the item code; the rack is the code of an active rack of the "
                    + "GRN branch; quantity defaults to 1. The reply says whether that medicine now MATCHes, is SHORT, "
                    + "OVER or UNEXPECTED. Needs purchase.grn-check.manage.")
    @ApiResponse(responseCode = "200", description = "Saved; the check and the outcome")
    @ApiResponse(responseCode = "400", description = "PURCHASE_GRN_CHECK_CODE_INVALID, PURCHASE_GRN_CHECK_BATCH_INVALID, "
            + "PURCHASE_GRN_QTY_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PURCHASE_GRN_CHECK_NOT_FOUND, PURCHASE_GRN_CHECK_ITEM_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "PURCHASE_GRN_CHECK_CLOSED")
    @ApiResponse(responseCode = "422", description = "PURCHASE_GRN_CHECK_RACK_UNKNOWN")
    @RequiresPermission("purchase.grn-check.manage")
    @PostMapping(path = "/{id}/scans", consumes = MediaType.APPLICATION_JSON_VALUE)
    GrnCheckScanResultResponse scan(@PathVariable UUID id, @Valid @RequestBody GrnCheckScanRequest r) {
        return service.scan(id, r);
    }

    @Operation(summary = "Remove a scan",
            description = "Only while the check is open, by whoever scanned it or by a manager. Needs "
                    + "purchase.grn-check.manage.")
    @ApiResponse(responseCode = "200", description = "Removed; the check")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED, PURCHASE_GRN_CHECK_SCAN_NOT_YOURS")
    @ApiResponse(responseCode = "404", description = "PURCHASE_GRN_CHECK_NOT_FOUND, PURCHASE_GRN_CHECK_SCAN_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "PURCHASE_GRN_CHECK_CLOSED")
    @RequiresPermission("purchase.grn-check.manage")
    @DeleteMapping("/{id}/scans/{scanId}")
    ResponseEntity<GrnCheckDetailResponse> removeScan(@PathVariable UUID id, @PathVariable UUID scanId) {
        return ok(service.removeScan(id, scanId));
    }

    @Operation(summary = "Complete the check",
            description = "Only when every medicine and batch matches the note exactly. If-Match = the version. Needs "
                    + "purchase.grn-check.manage.")
    @ApiResponse(responseCode = "200", description = "Completed; ETag = the new version")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PURCHASE_GRN_CHECK_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, PURCHASE_GRN_CHECK_CLOSED")
    @ApiResponse(responseCode = "422", description = "PURCHASE_GRN_CHECK_MISMATCH")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @RequiresPermission("purchase.grn-check.manage")
    @PostMapping("/{id}/complete")
    ResponseEntity<GrnCheckDetailResponse> complete(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        return ok(service.complete(id, Versions.fromIfMatch(ifMatch)));
    }

    private static ResponseEntity<GrnCheckDetailResponse> ok(GrnCheckDetailResponse d) {
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(d.version())).body(d);
    }

}
