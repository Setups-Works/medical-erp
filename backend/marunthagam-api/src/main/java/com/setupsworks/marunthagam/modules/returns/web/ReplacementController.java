package com.setupsworks.marunthagam.modules.returns.web;

import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.returns.service.ReplacementService;
import com.setupsworks.marunthagam.modules.returns.service.ReplacementService.Created;
import com.setupsworks.marunthagam.modules.returns.service.ReplacementService.Detail;
import com.setupsworks.marunthagam.modules.returns.service.ReplacementService.InvoiceOption;
import com.setupsworks.marunthagam.modules.returns.service.ReplacementService.NewReplacement;
import com.setupsworks.marunthagam.modules.returns.service.ReplacementService.NewReplacementLine;
import com.setupsworks.marunthagam.modules.returns.service.ReplacementService.Options;
import com.setupsworks.marunthagam.modules.returns.service.ReplacementService.Page;
import com.setupsworks.marunthagam.modules.returns.service.ReplacementService.ReturnLine;
import com.setupsworks.marunthagam.modules.returns.service.ReplacementService.SupplyLine;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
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

/** Replacement management (/returns/replacements, RET-07). Thin: validates, calls the service. Permissions are checked in the service. */
@RestController
@RequestMapping(path = "/api/v1/replacements", produces = MediaType.APPLICATION_JSON_VALUE)
@io.swagger.v3.oas.annotations.tags.Tag(name = "Replacements", description = "Replace goods a customer returned in kind instead of raising a credit note: promise quantities of returned lines, record the invoice "
        + "the replacement goods went out on, cancel a promise nothing was supplied against. Moves no stock and no money (the replacement invoice does). Every change sends If-Match (the version).")
class ReplacementController {

    private final ReplacementService service;

    ReplacementController(ReplacementService service) {
        this.service = service;
    }

    @Operation(summary = "Branches, statuses and limits", description = "Needs returns.replacement.view.")
    @GetMapping("/options")
    Options options() {
        return service.options();
    }

    @Operation(summary = "Replacements", description = "Filters: status (OPEN, FULFILLED, CANCELLED, ALL), customerId, q (number, customer or medicine, 2+ letters), from / to (date). summary counts every status and the units still owed. Needs returns.replacement.view.")
    @ApiResponse(responseCode = "200", description = "A page")
    @ApiResponse(responseCode = "400", description = "RETURNS_REPLACEMENT_STATUS_INVALID, _SEARCH_TOO_SHORT, _DATE_RANGE_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    Page list(@RequestParam(required = false) @Size(max = 20) String status, @RequestParam(required = false) UUID customerId, @RequestParam(required = false) @Size(max = 60) String q,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(status, customerId, q, from, to, page, size);
    }

    @Operation(summary = "A customer's returned lines that can still be replaced", description = "Lines of the customer's sales returns (not cancelled) with how much is already promised. Needs returns.replacement.view.")
    @ApiResponse(responseCode = "200", description = "OK")
    @ApiResponse(responseCode = "404", description = "RETURNS_REPLACEMENT_CUSTOMER_NOT_FOUND")
    @GetMapping("/return-lines")
    List<ReturnLine> returnLines(@RequestParam UUID customerId) {
        return service.returnLines(customerId);
    }

    @Operation(summary = "One replacement", description = "With its lines and the supplies recorded. ETag = the version. Needs returns.replacement.view.")
    @ApiResponse(responseCode = "200", description = "OK")
    @ApiResponse(responseCode = "404", description = "RETURNS_REPLACEMENT_NOT_FOUND")
    @GetMapping("/{id}")
    ResponseEntity<Detail> get(@PathVariable UUID id) {
        return ok(service.get(id));
    }

    @Operation(summary = "Invoices the replacement goods can be recorded on", description = "Posted invoices of the same customer with replacement-marked lines still free for the open lines. Needs returns.replacement.view.")
    @GetMapping("/{id}/invoices")
    List<InvoiceOption> invoices(@PathVariable UUID id) {
        return service.invoices(id);
    }

    @Operation(summary = "Promise replacement goods for returned lines", description = "Takes a number from the branch's RPL series. A repeated Idempotency-Key returns the same replacement (200). Needs returns.replacement.manage.")
    @ApiResponse(responseCode = "201", description = "Created")
    @ApiResponse(responseCode = "200", description = "Replayed")
    @ApiResponse(responseCode = "400", description = "RETURNS_REPLACEMENT_CUSTOMER_REQUIRED, _LINES_REQUIRED, _TOO_MANY_LINES, _LINE_REQUIRED, _QTY_INVALID, _NOTES_INVALID")
    @ApiResponse(responseCode = "422", description = "RETURNS_REPLACEMENT_QTY_EXCEEDS_RETURNED, _LINE_NOT_RETURNED, _DUPLICATE_LINE, _BRANCH_MIX, _CUSTOMER_INACTIVE, _NO_FINANCIAL_YEAR")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Detail> create(@Valid @RequestBody CreateRequest r, @RequestHeader(value = "Idempotency-Key", required = false) UUID key) {
        Created c = service.create(new NewReplacement(r.customerId(), r.notes(), r.lines().stream().map(l -> new NewReplacementLine(l.returnLineId(), l.qty())).toList()), key);
        Detail d = c.replacement();
        ResponseEntity.BodyBuilder b = c.replayed() ? ResponseEntity.ok() : ResponseEntity.created(URI.create("/api/v1/replacements/" + d.id()));
        return b.header(HttpHeaders.ETAG, Versions.etag(d.version())).body(d);
    }

    @Operation(summary = "Record the invoice replacement goods went out on", description = "If-Match = the version. Uses up the invoice's replacement quantity of the item. Fulfils the replacement when every line is done. Needs returns.replacement.manage.")
    @ApiResponse(responseCode = "200", description = "OK")
    @ApiResponse(responseCode = "422", description = "RETURNS_REPLACEMENT_INVOICE_INVALID, _QTY_EXCEEDS_DUE, _QTY_EXCEEDS_INVOICE, _LINE_NOT_FOUND, _DUPLICATE_LINE")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, RETURNS_REPLACEMENT_NOT_OPEN")
    @PostMapping(path = "/{id}/supplies", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Detail> supply(@PathVariable UUID id, @Valid @RequestBody SupplyRequest r, @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        return ok(service.supply(id, r.invoiceId(), r.lines().stream().map(l -> new SupplyLine(l.lineId(), l.qty())).toList(), ifMatch));
    }

    @Operation(summary = "Cancel a replacement", description = "Only while open and with nothing supplied. If-Match = the version. Needs returns.replacement.manage.")
    @ApiResponse(responseCode = "200", description = "OK")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, RETURNS_REPLACEMENT_NOT_OPEN, RETURNS_REPLACEMENT_NOT_CANCELLABLE")
    @PostMapping(path = "/{id}/cancel", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<Detail> cancel(@PathVariable UUID id, @Valid @RequestBody CancelRequest r, @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        return ok(service.cancel(id, r.reason(), ifMatch));
    }

    private static ResponseEntity<Detail> ok(Detail d) {
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(d.version())).body(d);
    }

    @Schema(name = "ReplacementNewLine")
    record LineRequest(@NotNull UUID returnLineId, @NotNull @Size(max = 20) String qty) {
    }

    @Schema(name = "ReplacementCreateRequest")
    record CreateRequest(@NotNull UUID customerId, @Size(max = 300) String notes, @NotEmpty @Valid List<LineRequest> lines) {
    }

    @Schema(name = "ReplacementSupplyLine")
    record SupplyLineRequest(@NotNull UUID lineId, @NotNull @Size(max = 20) String qty) {
    }

    @Schema(name = "ReplacementSupplyRequest")
    record SupplyRequest(@NotNull UUID invoiceId, @NotEmpty @Valid List<SupplyLineRequest> lines) {
    }

    @Schema(name = "ReplacementCancelRequest")
    record CancelRequest(@NotNull @Size(min = 1, max = 200) String reason) {
    }
}
