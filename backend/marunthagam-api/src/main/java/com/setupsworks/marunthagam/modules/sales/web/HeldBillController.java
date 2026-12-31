package com.setupsworks.marunthagam.modules.sales.web;

import java.net.URI;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.sales.dto.request.HeldBillFilter;
import com.setupsworks.marunthagam.modules.sales.dto.request.HeldBillHoldRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.HeldBillDetailResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.HeldBillPageResponse;
import com.setupsworks.marunthagam.modules.sales.service.HeldBillService;
import com.setupsworks.marunthagam.modules.sales.service.HeldBillService.Created;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Suspended (held) bills (POS-09, /sales/pos/held). The tenant comes from the token only.
 */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/sales/held-bills", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("sales.held.view")
@Tag(name = "Held bills", description = "Bills the counter sets aside while a customer fetches something. A held bill "
        + "reserves no stock and works out no price or tax: its lines are kept exactly as the POS sent them. It is "
        + "read-only; discarding is soft. Status: HELD, DISCARDED, RESUMED (set by the POS later). Quantities and "
        + "amounts are decimal text.")
class HeldBillController {

    private final HeldBillService service;

    HeldBillController(HeldBillService service) {
        this.service = service;
    }

    @Operation(summary = "Held bills (page envelope)",
            description = "Newest first. status = HELD (default), DISCARDED or ALL; branchId; q finds a label, "
                    + "customer name or medicine name (2+ characters); mine = true shows only the bills the signed-in "
                    + "person held. The summary counts follow branchId and mine, not status or q. actions says what "
                    + "the screen may offer (RESUME: recall it at the counter). Needs sales.held.view.")
    @ApiResponse(responseCode = "200", description = "One page of held bills")
    @ApiResponse(responseCode = "400", description = "SALES_HELD_SEARCH_TOO_SHORT, SALES_HELD_STATUS_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    HeldBillPageResponse listHeldBills(@RequestParam(required = false) @Size(max = 20) String status,
            @RequestParam(required = false) UUID branchId, @RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(defaultValue = "false") boolean mine, @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(new HeldBillFilter(status, branchId, q, mine), page, size);
    }

    @Operation(summary = "One held bill with its lines",
            description = "ETag = the version; send it back in If-Match to discard. Needs sales.held.view.")
    @ApiResponse(responseCode = "200", description = "The bill")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "SALES_HELD_NOT_FOUND (also another business's bill)")
    @GetMapping("/{id}")
    ResponseEntity<HeldBillDetailResponse> getHeldBill(@PathVariable UUID id) {
        HeldBillDetailResponse bill = service.get(id);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(bill.version())).body(bill);
    }

    @Operation(summary = "Hold a bill",
            description = "Needs sales.held.manage. The bill reserves no stock and nothing is recalculated: quantity, "
                    + "free quantity, MRP, rate and discount are stored as sent. The medicine name and batch number "
                    + "are taken from the server's records; a customer's name from the customer master. branchId may "
                    + "be left out when the person works at one branch only. Send an Idempotency-Key (UUID): "
                    + "repeating the request with the same key returns the same bill (200, Idempotent-Replayed: "
                    + "true) instead of a second one.")
    @ApiResponse(responseCode = "201", description = "Held; Location and ETag set")
    @ApiResponse(responseCode = "200", description = "Replay of an earlier hold with the same Idempotency-Key")
    @ApiResponse(responseCode = "400", description = "Field errors (COMMON_VALIDATION_FAILED), SALES_HELD_LINES_REQUIRED, "
            + "SALES_HELD_QTY_INVALID, SALES_HELD_BRANCH_REQUIRED, SALES_HELD_BRANCH_INVALID and the other SALES_HELD_*_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "SALES_HELD_BRANCH_NOT_FOUND, SALES_HELD_ITEM_NOT_FOUND, "
            + "SALES_HELD_BATCH_NOT_FOUND, SALES_HELD_PARTY_NOT_FOUND (also another business's)")
    @ApiResponse(responseCode = "409", description = "SALES_HELD_LIMIT_REACHED")
    @ApiResponse(responseCode = "422", description = "SALES_HELD_TOO_MANY_LINES, SALES_HELD_ITEM_INACTIVE, "
            + "SALES_HELD_BATCH_MISMATCH, SALES_HELD_PARTY_INACTIVE, SALES_HELD_NO_BRANCH, COMMON_IDEMPOTENCY_MISMATCH")
    @RequiresPermission("sales.held.manage")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<HeldBillDetailResponse> holdBill(@Valid @RequestBody HeldBillHoldRequest r,
            @Parameter(description = "Client-generated UUID; repeat it when retrying the same hold")
            @RequestHeader(name = "Idempotency-Key", required = false) UUID idempotencyKey) {
        Created created = service.hold(r, idempotencyKey);
        HeldBillDetailResponse bill = created.bill();
        ResponseEntity.BodyBuilder res = created.replayed() ? ResponseEntity.ok().header("Idempotent-Replayed", "true")
                : ResponseEntity.status(HttpStatus.CREATED);
        return res.location(URI.create("/api/v1/sales/held-bills/" + bill.id()))
                .header(HttpHeaders.ETAG, Versions.etag(bill.version())).body(bill);
    }

    @Operation(summary = "Discard a held bill",
            description = "HELD to DISCARDED. If-Match = the version. The bill stays on record as Discarded and can't "
                    + "be changed again. Any holder of sales.held.manage may discard any held bill of the business.")
    @ApiResponse(responseCode = "200", description = "Discarded; ETag = the new version")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "SALES_HELD_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "SALES_HELD_NOT_HELD, COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @RequiresPermission("sales.held.manage")
    @PostMapping("/{id}/discard")
    ResponseEntity<HeldBillDetailResponse> discardHeldBill(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        HeldBillDetailResponse bill = service.discard(id, Versions.fromIfMatch(ifMatch));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(bill.version())).body(bill);
    }

}
