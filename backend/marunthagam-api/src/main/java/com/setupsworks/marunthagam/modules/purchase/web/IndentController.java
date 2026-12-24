package com.setupsworks.marunthagam.modules.purchase.web;

import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.purchase.service.IndentService;
import com.setupsworks.marunthagam.modules.purchase.service.IndentService.Consolidation;
import com.setupsworks.marunthagam.modules.purchase.service.IndentService.Created;
import com.setupsworks.marunthagam.modules.purchase.service.IndentService.Detail;
import com.setupsworks.marunthagam.modules.purchase.service.IndentService.NewIndent;
import com.setupsworks.marunthagam.modules.purchase.service.IndentService.Options;
import com.setupsworks.marunthagam.modules.purchase.service.IndentService.OrderRequest;
import com.setupsworks.marunthagam.modules.purchase.service.IndentService.OrderResult;
import com.setupsworks.marunthagam.modules.purchase.service.IndentService.OutletStatus;
import com.setupsworks.marunthagam.modules.purchase.service.IndentService.Page;
import com.setupsworks.marunthagam.modules.purchase.service.IndentService.SendRequest;
import com.setupsworks.marunthagam.modules.purchase.service.IndentService.SendResult;
import com.setupsworks.marunthagam.modules.purchase.service.IndentService.Suggestions;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Chain indents (PUR-20): outlets raise them, head office consolidates them. Permissions are checked in the service. */
@RestController
@org.springframework.validation.annotation.Validated
@RequestMapping(path = "/api/v1/indents", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Indents", description = "Outlet requests for stock: raised by an outlet, put on a purchase order or sent from a warehouse by head office.")
class IndentController {

    @Schema(name = "IndentReasonRequest")
    record ReasonRequest(String reason) {
    }

    private final IndentService service;

    IndentController(IndentService service) {
        this.service = service;
    }

    @Operation(operationId = "getIndentOptions", summary = "Branches the person works at, limits and what they may do")
    @ApiResponse(responseCode = "200", description = "Options")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/options")
    Options options() {
        return service.options();
    }

    @Operation(operationId = "listIndents", summary = "Indents, newest first",
            description = "Needs purchase.indent.view. Head office (purchase.indent.consolidate) sees every outlet; others see their own branches. "
                    + "Filter by status (DRAFT, SUBMITTED, PARTIAL, FULFILLED, CLOSED, CANCELLED), outlet or number.")
    @ApiResponse(responseCode = "200", description = "One page")
    @ApiResponse(responseCode = "400", description = "PURCHASE_INDENT_STATUS_INVALID")
    @GetMapping
    Page list(@RequestParam(required = false) String status, @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) String q, @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(status, branchId, q, page, size);
    }

    @Operation(operationId = "getIndentOutletStatus", summary = "Indent status per outlet",
            description = "How many indents of each status every outlet has. Needs purchase.indent.view.")
    @ApiResponse(responseCode = "200", description = "One entry per outlet")
    @GetMapping("/outlet-status")
    List<OutletStatus> outletStatus() {
        return service.outletStatus();
    }

    @Operation(operationId = "getIndentSuggestions", summary = "What an outlet would order from its min / max levels",
            description = "Needs purchase.indent.manage. Medicines at or below their minimum, up to the maximum (else the reorder quantity), "
                    + "less what the outlet already asked for on open indents.")
    @ApiResponse(responseCode = "200", description = "Suggested lines")
    @ApiResponse(responseCode = "400", description = "PURCHASE_INDENT_BRANCH_INVALID, PURCHASE_INDENT_BRANCH_REQUIRED")
    @GetMapping("/suggestions")
    Suggestions suggestions(@RequestParam(required = false) UUID branchId) {
        return service.suggestions(branchId);
    }

    @Operation(operationId = "getIndentConsolidation", summary = "Head office's list of open lines grouped by medicine",
            description = "Needs purchase.indent.consolidate. warehouseBranchId (optional) adds what that branch holds of each medicine.")
    @ApiResponse(responseCode = "200", description = "Open lines per medicine with their outlets")
    @GetMapping("/consolidation")
    Consolidation consolidation(@RequestParam(required = false) UUID warehouseBranchId) {
        return service.consolidation(warehouseBranchId);
    }

    @Operation(operationId = "getIndent", summary = "One indent with its lines and what happened to each")
    @ApiResponse(responseCode = "200", description = "The indent; ETag = version")
    @ApiResponse(responseCode = "404", description = "PURCHASE_INDENT_NOT_FOUND (also another business's, or an outlet you don't work at)")
    @GetMapping("/{id}")
    ResponseEntity<Detail> get(@PathVariable UUID id) {
        return reply(HttpStatus.OK, service.get(id));
    }

    @Operation(operationId = "createIndent", summary = "Raise an indent (as a draft)",
            description = "Needs purchase.indent.manage and work at the outlet. Takes the next number of the outlet's Indent series. "
                    + "Send an Idempotency-Key (UUID): repeating the request returns the same indent (200).")
    @ApiResponse(responseCode = "201", description = "Created")
    @ApiResponse(responseCode = "200", description = "Replay of an earlier create with the same Idempotency-Key")
    @ApiResponse(responseCode = "400", description = "Field errors, PURCHASE_INDENT_LINES_REQUIRED, PURCHASE_INDENT_QTY_INVALID, PURCHASE_INDENT_NEEDED_BY_INVALID, PURCHASE_INDENT_BRANCH_INVALID")
    @ApiResponse(responseCode = "404", description = "PURCHASE_INDENT_ITEM_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "TENANCY_NUMBER_SERIES_MISSING")
    @ApiResponse(responseCode = "422", description = "PURCHASE_INDENT_DUPLICATE_ITEM, PURCHASE_INDENT_ITEM_INACTIVE, CATALOG_ITEM_DISCONTINUED, PURCHASE_INDENT_NO_FINANCIAL_YEAR")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Detail> create(@RequestBody NewIndent request,
            @RequestHeader(name = "Idempotency-Key", required = false) UUID idempotencyKey) {
        Created c = service.create(request, idempotencyKey);
        return reply(c.replayed() ? HttpStatus.OK : HttpStatus.CREATED, c.indent());
    }

    @Operation(operationId = "updateIndent", summary = "Change a draft indent", description = "Replaces the date, notes and every line. If-Match = version.")
    @ApiResponse(responseCode = "200", description = "Changed")
    @ApiResponse(responseCode = "409", description = "PURCHASE_INDENT_NOT_DRAFT, COMMON_VERSION_CONFLICT")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Detail> update(@PathVariable UUID id, @RequestHeader(HttpHeaders.IF_MATCH) String ifMatch, @RequestBody NewIndent request) {
        return reply(HttpStatus.OK, service.update(id, request, ifMatch));
    }

    @Operation(operationId = "submitIndent", summary = "Send a draft indent to head office", description = "If-Match = version.")
    @ApiResponse(responseCode = "200", description = "Submitted")
    @ApiResponse(responseCode = "409", description = "PURCHASE_INDENT_NOT_DRAFT, COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "422", description = "PURCHASE_INDENT_NO_LINES")
    @PostMapping("/{id}/submit")
    ResponseEntity<Detail> submit(@PathVariable UUID id, @RequestHeader(HttpHeaders.IF_MATCH) String ifMatch) {
        return reply(HttpStatus.OK, service.submit(id, ifMatch));
    }

    @Operation(operationId = "cancelIndent", summary = "Withdraw an indent head office has not started on", description = "If-Match = version.")
    @ApiResponse(responseCode = "200", description = "Cancelled")
    @ApiResponse(responseCode = "400", description = "PURCHASE_INDENT_REASON_INVALID")
    @ApiResponse(responseCode = "409", description = "PURCHASE_INDENT_NOT_CANCELLABLE, COMMON_VERSION_CONFLICT")
    @PostMapping(path = "/{id}/cancel", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Detail> cancel(@PathVariable UUID id, @RequestHeader(HttpHeaders.IF_MATCH) String ifMatch, @RequestBody ReasonRequest request) {
        return reply(HttpStatus.OK, service.cancel(id, request.reason(), ifMatch));
    }

    @Operation(operationId = "orderIndentLines", summary = "Put open lines on one supplier purchase order",
            description = "Needs purchase.indent.consolidate and purchase.order.manage. The chosen open lines are summed per medicine into a "
                    + "draft purchase order; each line is marked ordered with the order's number. A rate is required for every medicine. "
                    + "Send an Idempotency-Key.")
    @ApiResponse(responseCode = "200", description = "The purchase order made")
    @ApiResponse(responseCode = "400", description = "PURCHASE_INDENT_LINES_REQUIRED, PURCHASE_INDENT_RATE_REQUIRED, purchase order field errors")
    @ApiResponse(responseCode = "409", description = "PURCHASE_INDENT_LINE_NOT_OPEN, TENANCY_NUMBER_SERIES_MISSING")
    @PostMapping(path = "/consolidation/purchase-order", consumes = MediaType.APPLICATION_JSON_VALUE)
    OrderResult order(@RequestBody OrderRequest request, @RequestHeader(name = "Idempotency-Key", required = false) UUID idempotencyKey) {
        return service.orderFromSupplier(request, idempotencyKey);
    }

    @Operation(operationId = "sendIndentFromWarehouse", summary = "Send lines of one indent from a warehouse branch by stock transfer",
            description = "Needs purchase.indent.consolidate and work at the sending branch. Stock leaves the sender earliest expiry first and is in "
                    + "transit until the outlet receives it. A line may be sent in a smaller quantity than asked, never a larger one.")
    @ApiResponse(responseCode = "200", description = "The transfer made")
    @ApiResponse(responseCode = "409", description = "PURCHASE_INDENT_NOT_OPEN, PURCHASE_INDENT_LINE_NOT_OPEN, INVENTORY_INSUFFICIENT_STOCK")
    @ApiResponse(responseCode = "422", description = "PURCHASE_INDENT_SAME_BRANCH, PURCHASE_INDENT_LINE_MISMATCH, PURCHASE_INDENT_QTY_ABOVE_ASKED")
    @PostMapping(path = "/consolidation/transfer", consumes = MediaType.APPLICATION_JSON_VALUE)
    SendResult send(@RequestBody SendRequest request) {
        return service.sendFromWarehouse(request);
    }

    @Operation(operationId = "declineIndentLine", summary = "Decline an open line with a reason", description = "Needs purchase.indent.consolidate.")
    @ApiResponse(responseCode = "200", description = "The indent after the change")
    @ApiResponse(responseCode = "400", description = "PURCHASE_INDENT_REASON_INVALID")
    @ApiResponse(responseCode = "409", description = "PURCHASE_INDENT_LINE_NOT_OPEN")
    @PostMapping(path = "/lines/{lineId}/decline", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Detail> decline(@PathVariable UUID lineId, @RequestBody ReasonRequest request) {
        return reply(HttpStatus.OK, service.decline(lineId, request.reason()));
    }

    private static ResponseEntity<Detail> reply(HttpStatus status, Detail d) {
        ResponseEntity.BodyBuilder b = ResponseEntity.status(status).header(HttpHeaders.ETAG, Versions.etag(d.version()));
        if (status == HttpStatus.CREATED) {
            b.location(URI.create("/api/v1/indents/" + d.id()));
        }
        return b.body(d);
    }
}
