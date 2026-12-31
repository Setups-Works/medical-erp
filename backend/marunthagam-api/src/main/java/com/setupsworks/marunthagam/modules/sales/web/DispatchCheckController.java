package com.setupsworks.marunthagam.modules.sales.web;

import java.net.URI;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.sales.dto.request.DispatchCheckScanRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.DispatchCheckPageResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.DispatchCheckResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.DispatchCheckScanResultResponse;
import com.setupsworks.marunthagam.modules.sales.service.DispatchCheckService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;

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

/** Dispatch checking (WHS-19). Thin: validates, calls the service. The permission is checked here. */
@RestController
@RequestMapping(path = "/api/v1/dispatch-checks", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("sales.dispatch-check.view")
@Tag(name = "Dispatch checks", description = "Scan every medicine and batch of a packed delivery challan against the "
        + "challan before it leaves. Status: OPEN, COMPLETED. Row outcome: MATCH, SHORT, OVER, UNEXPECTED. Quantities "
        + "are decimal text with 3 decimals.")
class DispatchCheckController {

    private final DispatchCheckService service;

    DispatchCheckController(DispatchCheckService service) {
        this.service = service;
    }

    @Operation(summary = "Dispatch checks, newest first",
            description = "Optional status filter (OPEN or COMPLETED). Needs sales.dispatch-check.view.")
    @ApiResponse(responseCode = "200", description = "The checks")
    @ApiResponse(responseCode = "400", description = "SALES_DISPATCH_CHECK_STATUS_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    DispatchCheckPageResponse list(@RequestParam(required = false) @Size(max = 20) String status) {
        return service.list(status);
    }

    @Operation(summary = "One check with its rows (expected vs scanned) and scans",
            description = "ETag = the version; send it in If-Match to complete. Needs sales.dispatch-check.view.")
    @ApiResponse(responseCode = "200", description = "The check")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "SALES_DISPATCH_CHECK_NOT_FOUND (also another tenant's check)")
    @GetMapping("/{id}")
    ResponseEntity<DispatchCheckResponse> get(@PathVariable UUID id) {
        return ok(service.get(id));
    }

    @Operation(summary = "The check of a delivery challan",
            description = "404 SALES_DISPATCH_CHECK_NOT_FOUND when nobody has started one. Needs sales.dispatch-check.view.")
    @ApiResponse(responseCode = "200", description = "The check")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "SALES_DISPATCH_CHECK_NOT_FOUND")
    @GetMapping("/by-challan/{challanId}")
    ResponseEntity<DispatchCheckResponse> byChallan(@PathVariable UUID challanId) {
        return ok(service.forChallan(challanId));
    }

    @Operation(summary = "Start checking a packed challan",
            description = "Opens the check; if one is already open it is returned, so several checkers share it. The "
                    + "challan must be PACKED and at a branch the person works at. Needs sales.dispatch-check.manage.")
    @ApiResponse(responseCode = "201", description = "Started; Location and ETag set")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "SALES_CHALLAN_NOT_FOUND (also another tenant's challan)")
    @ApiResponse(responseCode = "422", description = "SALES_DISPATCH_CHECK_NOT_PACKED, SALES_DISPATCH_CHECK_BRANCH_INVALID")
    @RequiresPermission("sales.dispatch-check.manage")
    @PostMapping(path = "/by-challan/{challanId}")
    ResponseEntity<DispatchCheckResponse> start(@PathVariable UUID challanId) {
        DispatchCheckResponse d = service.start(challanId);
        return ResponseEntity.status(HttpStatus.CREATED).location(URI.create("/api/v1/dispatch-checks/" + d.id()))
                .header(HttpHeaders.ETAG, Versions.etag(d.version())).body(d);
    }

    @Operation(summary = "Scan one medicine and batch",
            description = "The code is a barcode or the item code; the batch must be one the branch holds for that "
                    + "medicine; quantity defaults to 1. The reply says whether that medicine now MATCHes, is SHORT, "
                    + "OVER or UNEXPECTED. Needs sales.dispatch-check.manage.")
    @ApiResponse(responseCode = "200", description = "Saved; the check and the outcome")
    @ApiResponse(responseCode = "400", description = "SALES_DISPATCH_CHECK_CODE_INVALID, SALES_DISPATCH_CHECK_BATCH_INVALID, "
            + "SALES_ORDER_QTY_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "SALES_DISPATCH_CHECK_NOT_FOUND, SALES_DISPATCH_CHECK_ITEM_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "SALES_DISPATCH_CHECK_CLOSED")
    @ApiResponse(responseCode = "422", description = "SALES_DISPATCH_CHECK_BATCH_UNKNOWN")
    @RequiresPermission("sales.dispatch-check.manage")
    @PostMapping(path = "/{id}/scans", consumes = MediaType.APPLICATION_JSON_VALUE)
    DispatchCheckScanResultResponse scan(@PathVariable UUID id, @Valid @RequestBody DispatchCheckScanRequest r) {
        return service.scan(id, r);
    }

    @Operation(summary = "Remove a scan",
            description = "Only while the check is open, by whoever scanned it or by a manager. Needs "
                    + "sales.dispatch-check.manage.")
    @ApiResponse(responseCode = "200", description = "Removed; the check")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED, SALES_DISPATCH_CHECK_SCAN_NOT_YOURS")
    @ApiResponse(responseCode = "404", description = "SALES_DISPATCH_CHECK_NOT_FOUND, SALES_DISPATCH_CHECK_SCAN_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "SALES_DISPATCH_CHECK_CLOSED")
    @RequiresPermission("sales.dispatch-check.manage")
    @DeleteMapping("/{id}/scans/{scanId}")
    ResponseEntity<DispatchCheckResponse> removeScan(@PathVariable UUID id, @PathVariable UUID scanId) {
        return ok(service.removeScan(id, scanId));
    }

    @Operation(summary = "Complete the check",
            description = "Only when every medicine matches the challan exactly. If-Match = the version. Needs "
                    + "sales.dispatch-check.manage.")
    @ApiResponse(responseCode = "200", description = "Completed; ETag = the new version")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "SALES_DISPATCH_CHECK_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, SALES_DISPATCH_CHECK_CLOSED")
    @ApiResponse(responseCode = "422", description = "SALES_DISPATCH_CHECK_MISMATCH")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @RequiresPermission("sales.dispatch-check.manage")
    @PostMapping("/{id}/complete")
    ResponseEntity<DispatchCheckResponse> complete(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        return ok(service.complete(id, Versions.fromIfMatch(ifMatch)));
    }

    private static ResponseEntity<DispatchCheckResponse> ok(DispatchCheckResponse d) {
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(d.version())).body(d);
    }

}
