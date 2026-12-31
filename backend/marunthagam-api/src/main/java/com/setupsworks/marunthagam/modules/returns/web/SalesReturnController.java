package com.setupsworks.marunthagam.modules.returns.web;

import java.net.URI;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.returns.dto.request.NoBillReturnRequest;
import com.setupsworks.marunthagam.modules.returns.dto.request.SalesReturnCancelRequest;
import com.setupsworks.marunthagam.modules.returns.dto.request.SalesReturnCreateRequest;
import com.setupsworks.marunthagam.modules.returns.dto.request.SalesReturnPostRequest;
import com.setupsworks.marunthagam.modules.returns.dto.request.SalesReturnUpdateRequest;
import com.setupsworks.marunthagam.modules.returns.dto.response.NoBillGoodsPageResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.ReturnableInvoiceDetailResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.ReturnableInvoicePageResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.SalesReturnDetailResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.SalesReturnOptionsResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.SalesReturnPageResponse;
import com.setupsworks.marunthagam.modules.returns.service.NoBillReturnService;
import com.setupsworks.marunthagam.modules.returns.service.ReturnPostingService;
import com.setupsworks.marunthagam.modules.returns.service.SalesReturnDraftService;
import com.setupsworks.marunthagam.modules.returns.service.SalesReturnInvoiceService;
import com.setupsworks.marunthagam.modules.returns.service.SalesReturnService;
import com.setupsworks.marunthagam.modules.returns.service.SalesReturnService.Filters;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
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

/**
 * Sales returns (RET-01, POS-12, /sales/returns and /sales/returns/new): the history, draft returns against a
 * posted invoice (written, changed, cancelled) and posting them. Thin: validates the request, calls the service. The permission is checked here (posting a
 * return without its bill needs one more, which its service checks); the tenant comes from the token only.
 */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/sales-returns", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("returns.sales.view")
@Tag(name = "Sales returns", description = "Goods a customer brings back. Status: DRAFT, POSTED, CANCELLED. A "
        + "draft is a record only (no stock back, no credit note) and can be changed; posting it brings saleable "
        + "stock back and raises the credit note. Money and quantities are decimal text with 4 decimals.")
class SalesReturnController {

    private final SalesReturnService service;
    private final SalesReturnDraftService drafts;
    private final SalesReturnInvoiceService invoices;

    private final ReturnPostingService posting;
    private final NoBillReturnService noBill;

    SalesReturnController(SalesReturnService service, SalesReturnDraftService drafts,
            SalesReturnInvoiceService invoices,
            ReturnPostingService posting, NoBillReturnService noBill) {
        this.noBill = noBill;
        this.posting = posting;
        this.service = service;
        this.drafts = drafts;
        this.invoices = invoices;
    }

    @Operation(summary = "Save a draft sales return",
            description = "Needs returns.sales.manage. Made against one POSTED invoice of a branch the person works "
                    + "at; the return takes the invoice's branch and customer, the next number of that branch's "
                    + "Sales return (SR) series for today's financial year, and today's date. Each line names an "
                    + "invoice line once, with a quantity (above 0, up to 4 decimals) of at most what is still "
                    + "returnable; restockState is SALEABLE, NOT_SALEABLE or PENDING (default). Amounts are a "
                    + "pro-rated snapshot of the sold line. A draft is a record only: no stock comes back, no credit "
                    + "note. Send an Idempotency-Key (UUID): the same key returns the same return (200).")
    @ApiResponse(responseCode = "201", description = "Created; Location and ETag set")
    @ApiResponse(responseCode = "200", description = "Replay of an earlier create with the same Idempotency-Key")
    @ApiResponse(responseCode = "400", description = "Field errors, RETURNS_SALES_INVOICE_REQUIRED, "
            + "RETURNS_SALES_REASON_INVALID, RETURNS_SALES_LINES_REQUIRED, RETURNS_SALES_TOO_MANY_LINES, "
            + "RETURNS_SALES_LINE_REQUIRED, RETURNS_SALES_QTY_INVALID, RETURNS_SALES_RESTOCK_STATE_INVALID, "
            + "RETURNS_SALES_NOTES_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "RETURNS_SALES_INVOICE_NOT_FOUND (also another tenant's or an "
            + "unposted invoice), RETURNS_SALES_LINE_NOT_ON_INVOICE")
    @ApiResponse(responseCode = "409", description = "TENANCY_NUMBER_SERIES_*")
    @ApiResponse(responseCode = "422", description = "RETURNS_QTY_EXCEEDS_SOLD, RETURNS_SALES_DUPLICATE_LINE, "
            + "RETURNS_SALES_NO_FINANCIAL_YEAR, COMMON_IDEMPOTENCY_MISMATCH")
    @RequiresPermission("returns.sales.manage")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<SalesReturnDetailResponse> create(@Valid @RequestBody SalesReturnCreateRequest body,
            @RequestHeader(name = "Idempotency-Key", required = false) UUID idempotencyKey) {
        SalesReturnDraftService.Created c = drafts.create(body, idempotencyKey);
        SalesReturnDetailResponse r = c.salesReturn();
        ResponseEntity.BodyBuilder reply = c.replayed() ? ResponseEntity.ok()
                : ResponseEntity.created(URI.create("/api/v1/sales-returns/" + r.id()));
        return reply.header(HttpHeaders.ETAG, Versions.etag(r.version())).body(r);
    }

    @Operation(operationId = "updateSalesReturn", summary = "Change a draft sales return",
            description = "Needs returns.sales.manage and If-Match. Only a draft. The reason, the notes and the lines are "
                    + "replaced; the invoice, the number, the date and the branch stay. The same checks as a new return, "
                    + "with this draft's own quantities free again. An inspected line keeps its result while its quantity "
                    + "stays (restockState is not read); with another quantity it waits for inspection again. Another "
                    + "total withdraws the approval: posting asks for it again.")
    @ApiResponse(responseCode = "200", description = "Changed; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "Field errors and RETURNS_SALES_* as for a new return")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "RETURNS_SALES_RETURN_NOT_FOUND (also another tenant's return), "
            + "RETURNS_SALES_INVOICE_NOT_FOUND, RETURNS_SALES_LINE_NOT_ON_INVOICE")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, RETURNS_SALES_NOT_EDITABLE, "
            + "RETURNS_SALES_LINE_REPLACED")
    @ApiResponse(responseCode = "422", description = "RETURNS_QTY_EXCEEDS_SOLD, RETURNS_SALES_DUPLICATE_LINE")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @RequiresPermission("returns.sales.manage")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<SalesReturnDetailResponse> update(@PathVariable UUID id, @Valid @RequestBody SalesReturnUpdateRequest body,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        SalesReturnDetailResponse r = drafts.update(id, body, Versions.fromIfMatch(ifMatch));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(r.version())).body(r);
    }

    @Operation(operationId = "searchNoBillGoods", summary = "Medicines that may come back without the bill",
            description = "Needs returns.sales.manage and the setting returns.no_bill_allowed. The batches this branch sold "
                    + "over the counter in the last returns.no_bill_days days whose medicine name or batch number contains q "
                    + "(2+ characters). available is what was sold less what came back; refundEach is the lower of the last "
                    + "price paid, tax included, and the MRP. problem says why a batch can't come back without its bill.")
    @ApiResponse(responseCode = "200", description = "The batches")
    @ApiResponse(responseCode = "400", description = "RETURNS_SALES_SEARCH_TOO_SHORT")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "RETURNS_SALES_BRANCH_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "RETURNS_NO_BILL_OFF")
    @RequiresPermission("returns.sales.manage")
    @GetMapping("/no-bill/goods")
    NoBillGoodsPageResponse noBillGoods(@RequestParam UUID branchId, @RequestParam @Size(max = 100) String q) {
        return noBill.search(branchId, q);
    }

    @Operation(operationId = "createNoBillReturn", summary = "Save a draft return without the bill",
            description = "Needs returns.sales.manage and the setting returns.no_bill_allowed. Every line is checked as in "
                    + "/no-bill/goods. No GST is reversed: a GST credit note must name its invoice. Posting needs "
                    + "returns.sales.nobill. Send an Idempotency-Key (UUID): the same key returns the same return (200).")
    @ApiResponse(responseCode = "201", description = "Created; Location and ETag set")
    @ApiResponse(responseCode = "200", description = "Replay of an earlier create with the same Idempotency-Key")
    @ApiResponse(responseCode = "400", description = "Field errors, RETURNS_SALES_CUSTOMER_REQUIRED, RETURNS_NO_BILL_NOT_SEALED, "
            + "RETURNS_SALES_*")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "RETURNS_SALES_BRANCH_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "RETURNS_NO_BILL_OFF, TENANCY_NUMBER_SERIES_*")
    @ApiResponse(responseCode = "422", description = "RETURNS_NO_BILL_NOT_SOLD_HERE, RETURNS_NO_BILL_NOT_ALLOWED, "
            + "RETURNS_QTY_EXCEEDS_SOLD, RETURNS_SALES_DUPLICATE_LINE, COMMON_IDEMPOTENCY_MISMATCH")
    @RequiresPermission("returns.sales.manage")
    @PostMapping(path = "/no-bill", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<SalesReturnDetailResponse> createNoBill(@Valid @RequestBody NoBillReturnRequest body,
            @RequestHeader(name = "Idempotency-Key", required = false) UUID idempotencyKey) {
        SalesReturnDraftService.Created c = noBill.create(body, idempotencyKey);
        SalesReturnDetailResponse r = c.salesReturn();
        ResponseEntity.BodyBuilder reply = c.replayed() ? ResponseEntity.ok()
                : ResponseEntity.created(URI.create("/api/v1/sales-returns/" + r.id()));
        return reply.header(HttpHeaders.ETAG, Versions.etag(r.version())).body(r);
    }

    @Operation(summary = "Cancel a draft sales return",
            description = "Needs returns.sales.manage and If-Match. Only a draft; the reason is kept and the "
                    + "quantities it held become returnable again.")
    @ApiResponse(responseCode = "200", description = "Cancelled")
    @ApiResponse(responseCode = "400", description = "RETURNS_SALES_CANCEL_REASON_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "RETURNS_SALES_RETURN_NOT_FOUND (also another tenant's return)")
    @ApiResponse(responseCode = "409", description = "RETURNS_SALES_NOT_CANCELLABLE, COMMON_VERSION_CONFLICT")
    @RequiresPermission("returns.sales.manage")
    @PostMapping(path = "/{id}/cancel", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<SalesReturnDetailResponse> cancel(@PathVariable UUID id, @Valid @RequestBody SalesReturnCancelRequest body,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        SalesReturnDetailResponse r = drafts.cancel(id, body, Versions.fromIfMatch(ifMatch));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(r.version())).body(r);
    }

    @Operation(summary = "Post a draft sales return",
            description = "Needs returns.sales.manage and If-Match, and returns.sales.nobill for a return without its bill. Every line must be inspected. In one transaction the "
                    + "saleable lines go back to their batches, a credit note is raised with the chosen settlement and "
                    + "its voucher is posted. Send an Idempotency-Key (UUID) to repeat safely.")
    @ApiResponse(responseCode = "200", description = "Posted")
    @ApiResponse(responseCode = "400", description = "RETURNS_SETTLE_MODE_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "RETURNS_SALES_RETURN_NOT_FOUND (also another tenant's return)")
    @ApiResponse(responseCode = "409", description = "RETURNS_NOT_POSTABLE, RETURNS_APPROVAL_PENDING, "
            + "RETURNS_SALES_INVOICE_NOT_POSTED, RETURNS_NO_BILL_OFF, COMMON_VERSION_CONFLICT, TENANCY_NUMBER_SERIES_*")
    @ApiResponse(responseCode = "422", description = "RETURNS_INSPECTION_PENDING, RETURNS_BATCH_UNKNOWN, "
            + "RETURNS_SETTLE_NEEDS_CUSTOMER, RETURNS_CREDIT_NOTE_TOO_LATE, RETURNS_NO_FINANCIAL_YEAR")
    @RequiresPermission("returns.sales.manage")
    @PostMapping(path = "/{id}/post", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<SalesReturnDetailResponse> post(@PathVariable UUID id, @Valid @RequestBody SalesReturnPostRequest body,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @RequestHeader(name = "Idempotency-Key", required = false) UUID idempotencyKey) {
        SalesReturnDetailResponse r = posting.postSales(id, body.settleMode(), Versions.fromIfMatch(ifMatch), idempotencyKey);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(r.version())).body(r);
    }

    @Operation(summary = "Posted invoices a return can be made against",
            description = "Needs returns.sales.manage. Only POSTED invoices of the branches the person works at, "
                    + "newest first, at most `limit` (see /options). q (2+ characters) matches the invoice number or "
                    + "the customer name; leave it out for the latest invoices. branchId narrows to one branch.")
    @ApiResponse(responseCode = "200", description = "The invoices")
    @ApiResponse(responseCode = "400", description = "RETURNS_SALES_SEARCH_TOO_SHORT")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "RETURNS_SALES_BRANCH_NOT_FOUND")
    @RequiresPermission("returns.sales.manage")
    @GetMapping("/returnable-invoices")
    ReturnableInvoicePageResponse returnableInvoices(@RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) UUID branchId) {
        return invoices.search(q, branchId);
    }

    @Operation(summary = "One posted invoice with what can still be returned",
            description = "Needs returns.sales.manage. Each line has soldQty, returnedQty (DRAFT and POSTED returns, "
                    + "not cancelled ones) and returnableQty.")
    @ApiResponse(responseCode = "200", description = "The invoice and its lines")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "RETURNS_SALES_INVOICE_NOT_FOUND (also another tenant's or an "
            + "unposted invoice)")
    @RequiresPermission("returns.sales.manage")
    @GetMapping("/returnable-invoices/{invoiceId}")
    ReturnableInvoiceDetailResponse returnableInvoice(@PathVariable UUID invoiceId) {
        return invoices.get(invoiceId);
    }

    @Operation(summary = "Sales returns (page envelope)",
            description = "Returns of every branch of the tenant, newest return date first, drafts included. "
                    + "Filters (all optional): q (return number, customer name or invoice number, 2+ characters), "
                    + "status (DRAFT, POSTED, CANCELLED, any case), partyId (a customer), branchId, reason (a code "
                    + "from /options), from / to (return date, yyyy-MM-dd, inclusive; from not after to). net is "
                    + "the return total after round-off. summary covers the whole filtered set: returnCount, "
                    + "netTotal (POSTED returns only) and draftCount. actions lists what can be done on the page "
                    + "(NEW_RETURN, available when the person has returns.sales.manage; EXCHANGE, which "
                    + "also needs sales.bill.create). "
                    + "Needs returns.sales.view.")
    @ApiResponse(responseCode = "200", description = "One page of returns")
    @ApiResponse(responseCode = "400", description = "RETURNS_SALES_SEARCH_TOO_SHORT, RETURNS_SALES_STATUS_INVALID, "
            + "RETURNS_SALES_REASON_INVALID, RETURNS_SALES_DATE_RANGE_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "RETURNS_SALES_BRANCH_NOT_FOUND, "
            + "RETURNS_SALES_CUSTOMER_NOT_FOUND")
    @GetMapping
    SalesReturnPageResponse list(@RequestParam(required = false) @Size(max = 100) String q,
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
            description = "The return reasons, statuses and restock marks, and the limits of a new return (maxLines, "
                    + "invoiceSearchLimit, notesMaxLength, cancelReasonMaxLength). Needs returns.sales.view.")
    @ApiResponse(responseCode = "200", description = "Options")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/options")
    SalesReturnOptionsResponse options() {
        return service.options();
    }

    @Operation(summary = "One sales return with its lines",
            description = "ETag = the version. invoice is null when the return names no invoice. Needs "
                    + "returns.sales.view.")
    @ApiResponse(responseCode = "200", description = "The return")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "RETURNS_SALES_RETURN_NOT_FOUND (also another tenant's return)")
    @GetMapping("/{id}")
    ResponseEntity<SalesReturnDetailResponse> get(@PathVariable UUID id) {
        SalesReturnDetailResponse r = service.get(id);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(r.version())).body(r);
    }

}
