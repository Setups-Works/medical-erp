package com.setupsworks.marunthagam.modules.payment.web;

import java.net.URI;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.payment.dto.request.AddCollectionBillsRequest;
import com.setupsworks.marunthagam.modules.payment.dto.request.CancelCollectionSheetRequest;
import com.setupsworks.marunthagam.modules.payment.dto.request.CollectionEntryRequest;
import com.setupsworks.marunthagam.modules.payment.dto.request.CreateCollectionSheetRequest;
import com.setupsworks.marunthagam.modules.payment.dto.response.CollectionOpenInvoicesResponse;
import com.setupsworks.marunthagam.modules.payment.dto.response.CollectionReportResponse;
import com.setupsworks.marunthagam.modules.payment.dto.response.CollectionSheetDetailResponse;
import com.setupsworks.marunthagam.modules.payment.dto.response.CollectionSheetOptionsResponse;
import com.setupsworks.marunthagam.modules.payment.dto.response.CollectionSheetPageResponse;
import com.setupsworks.marunthagam.modules.payment.service.CollectionSheetService;
import com.setupsworks.marunthagam.modules.payment.service.CollectionSheetService.Created;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import org.springframework.format.annotation.DateTimeFormat;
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

/** Collection tagging (WHS-21). Thin: validates, calls the service. Permissions are checked here. */
@RestController
@RequestMapping(path = "/api/v1/collection-sheets", produces = MediaType.APPLICATION_JSON_VALUE)
@io.swagger.v3.oas.annotations.tags.Tag(name = "Collection sheets", description = "Tag outstanding sales invoices to a "
        + "salesman or collector, note what they collect against each bill, close the sheet, and compare assigned with "
        + "collected. A collection entry is the collector's report: it does not change the invoice or the ledger "
        + "(record the receipt on Receipts). Status: OPEN, CLOSED, CANCELLED. Amounts are decimal text, 2 decimals. "
        + "Every change sends If-Match (the version).")
class CollectionSheetController {

    private static final String VIEW = "payment.collection.view";
    private static final String MANAGE = "payment.collection.manage";

    private final CollectionSheetService service;

    CollectionSheetController(CollectionSheetService service) {
        this.service = service;
    }

    @Operation(summary = "What the screens need", description = "Branches, active salesmen, statuses and limits. "
            + "Needs payment.collection.view.")
    @ApiResponse(responseCode = "200", description = "The options")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/options")
    @RequiresPermission(VIEW)
    CollectionSheetOptionsResponse options() {
        return service.options();
    }

    @Operation(summary = "Collection sheets, newest first",
            description = "Filters status, salesmanId, from / to (sheet date), q (number or salesman, 2+ letters). "
                    + "Needs payment.collection.view.")
    @ApiResponse(responseCode = "200", description = "A page of sheets")
    @ApiResponse(responseCode = "400", description = "PAYMENT_COLLECTION_STATUS_INVALID, PAYMENT_SEARCH_TOO_SHORT, "
            + "PAYMENT_COLLECTION_DATE_RANGE_INVALID, PAYMENT_COLLECTION_PAGE_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    @RequiresPermission(VIEW)
    CollectionSheetPageResponse list(@RequestParam(required = false) @Size(max = 20) String status,
            @RequestParam(required = false) UUID salesmanId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) @Size(max = 60) String q,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size) {
        return service.list(status, salesmanId, from, to, q, page, size);
    }

    @Operation(summary = "Assigned vs collected per salesman",
            description = "Sheets dated in the range (default: this month), cancelled sheets left out. Needs "
                    + "payment.collection.view.")
    @ApiResponse(responseCode = "200", description = "The report")
    @ApiResponse(responseCode = "400", description = "PAYMENT_COLLECTION_DATE_RANGE_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/report")
    @RequiresPermission(VIEW)
    CollectionReportResponse report(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) UUID salesmanId) {
        return service.report(from, to, salesmanId);
    }

    @Operation(summary = "A customer's open bills",
            description = "Each with the number of the open sheet it is already on (null when free). Needs "
                    + "payment.collection.view.")
    @ApiResponse(responseCode = "200", description = "The open bills")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PAYMENT_COLLECTION_CUSTOMER_NOT_FOUND (also another tenant's)")
    @GetMapping("/open-invoices")
    @RequiresPermission(VIEW)
    CollectionOpenInvoicesResponse openInvoices(@RequestParam UUID customerId) {
        return service.openFor(customerId);
    }

    @Operation(summary = "One sheet with its bills and collections", description = "ETag = the version; send it in "
            + "If-Match with every change. Needs payment.collection.view.")
    @ApiResponse(responseCode = "200", description = "The sheet")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PAYMENT_COLLECTION_NOT_FOUND (also another tenant's sheet)")
    @GetMapping("/{id}")
    @RequiresPermission(VIEW)
    ResponseEntity<CollectionSheetDetailResponse> get(@PathVariable UUID id) {
        return ok(service.get(id));
    }

    @Operation(summary = "Tag bills to a salesman on a new sheet",
            description = "Needs payment.collection.manage. Takes the next number of the branch's Collection sheet "
                    + "series. The open amount of each bill is read from the books. A bill can be on one open sheet. "
                    + "Send an Idempotency-Key (UUID): the same key returns the same sheet (200).")
    @ApiResponse(responseCode = "201", description = "Created; Location and ETag set")
    @ApiResponse(responseCode = "200", description = "Replay of an earlier create with the same Idempotency-Key")
    @ApiResponse(responseCode = "400", description = "Field errors, PAYMENT_COLLECTION_BILLS_REQUIRED, "
            + "PAYMENT_COLLECTION_TOO_MANY_BILLS, PAYMENT_COLLECTION_NOTES_INVALID, PAYMENT_COLLECTION_BRANCH_REQUIRED, "
            + "PAYMENT_COLLECTION_BRANCH_INVALID, PAYMENT_COLLECTION_SALESMAN_REQUIRED")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PAYMENT_COLLECTION_SALESMAN_NOT_FOUND, "
            + "PAYMENT_COLLECTION_CUSTOMER_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "TENANCY_NUMBER_SERIES_MISSING, TENANCY_NUMBER_SERIES_INACTIVE, "
            + "TENANCY_NUMBER_SERIES_EXHAUSTED, PAYMENT_COLLECTION_BILL_TAKEN")
    @ApiResponse(responseCode = "422", description = "PAYMENT_COLLECTION_SALESMAN_INACTIVE, "
            + "PAYMENT_COLLECTION_BILL_NOT_OPEN, PAYMENT_COLLECTION_BILL_TAKEN, PAYMENT_COLLECTION_DUPLICATE_BILL, "
            + "PAYMENT_COLLECTION_NO_FINANCIAL_YEAR, COMMON_IDEMPOTENCY_MISMATCH")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @RequiresPermission(MANAGE)
    ResponseEntity<CollectionSheetDetailResponse> create(@Valid @RequestBody CreateCollectionSheetRequest r,
            @Parameter(description = "Client-generated UUID; repeat it when retrying the same create")
            @RequestHeader(name = "Idempotency-Key", required = false) UUID idempotencyKey) {
        Created c = service.create(r, idempotencyKey);
        if (c.replayed()) {
            return ok(c.sheet());
        }
        return ResponseEntity.status(HttpStatus.CREATED).location(URI.create("/api/v1/collection-sheets/" + c.sheet().id()))
                .header(HttpHeaders.ETAG, Versions.etag(c.sheet().version())).body(c.sheet());
    }

    @Operation(summary = "Tag more bills to an open sheet", description = "If-Match = the version. Needs "
            + "payment.collection.manage.")
    @ApiResponse(responseCode = "200", description = "Added; the sheet")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PAYMENT_COLLECTION_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, PAYMENT_COLLECTION_NOT_OPEN, "
            + "PAYMENT_COLLECTION_BILL_TAKEN")
    @ApiResponse(responseCode = "422", description = "PAYMENT_COLLECTION_BILL_NOT_OPEN, PAYMENT_COLLECTION_BILL_TAKEN, "
            + "PAYMENT_COLLECTION_DUPLICATE_BILL")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PostMapping(path = "/{id}/bills", consumes = MediaType.APPLICATION_JSON_VALUE)
    @RequiresPermission(MANAGE)
    ResponseEntity<CollectionSheetDetailResponse> addBills(@PathVariable UUID id, @Valid @RequestBody AddCollectionBillsRequest r,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        return ok(service.addBills(id, r, Versions.fromIfMatch(ifMatch)));
    }

    @Operation(summary = "Take a bill off an open sheet", description = "Not while collections are noted against it, "
            + "and not the last bill. If-Match = the version. Needs payment.collection.manage.")
    @ApiResponse(responseCode = "200", description = "Removed; the sheet")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PAYMENT_COLLECTION_NOT_FOUND, PAYMENT_COLLECTION_LINE_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, PAYMENT_COLLECTION_NOT_OPEN, "
            + "PAYMENT_COLLECTION_LINE_HAS_ENTRIES")
    @ApiResponse(responseCode = "422", description = "PAYMENT_COLLECTION_LAST_LINE")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @DeleteMapping("/{id}/bills/{lineId}")
    @RequiresPermission(MANAGE)
    ResponseEntity<CollectionSheetDetailResponse> removeBill(@PathVariable UUID id, @PathVariable UUID lineId,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        return ok(service.removeBill(id, lineId, Versions.fromIfMatch(ifMatch)));
    }

    @Operation(summary = "Note a collection against a bill",
            description = "What the collector reports: amount (at most what is still to collect on that bill), date "
                    + "between the sheet date and today, optional reference and note. Does not change the invoice or "
                    + "the ledger. Only while the sheet is open. If-Match = the version. Needs payment.collection.manage.")
    @ApiResponse(responseCode = "200", description = "Noted; the sheet")
    @ApiResponse(responseCode = "400", description = "Field errors, PAYMENT_COLLECTION_AMOUNT_INVALID, "
            + "PAYMENT_COLLECTION_REFERENCE_INVALID, PAYMENT_COLLECTION_NOTE_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PAYMENT_COLLECTION_NOT_FOUND, PAYMENT_COLLECTION_LINE_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, PAYMENT_COLLECTION_NOT_OPEN")
    @ApiResponse(responseCode = "422", description = "PAYMENT_COLLECTION_DATE_INVALID, PAYMENT_COLLECTION_AMOUNT_EXCEEDS")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PostMapping(path = "/{id}/entries", consumes = MediaType.APPLICATION_JSON_VALUE)
    @RequiresPermission(MANAGE)
    ResponseEntity<CollectionSheetDetailResponse> addEntry(@PathVariable UUID id, @Valid @RequestBody CollectionEntryRequest r,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        return ok(service.addEntry(id, r, Versions.fromIfMatch(ifMatch)));
    }

    @Operation(summary = "Remove a noted collection", description = "Only while the sheet is open. If-Match = the "
            + "version. Needs payment.collection.manage.")
    @ApiResponse(responseCode = "200", description = "Removed; the sheet")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PAYMENT_COLLECTION_NOT_FOUND, PAYMENT_COLLECTION_ENTRY_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, PAYMENT_COLLECTION_NOT_OPEN")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @DeleteMapping("/{id}/entries/{entryId}")
    @RequiresPermission(MANAGE)
    ResponseEntity<CollectionSheetDetailResponse> removeEntry(@PathVariable UUID id, @PathVariable UUID entryId,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        return ok(service.removeEntry(id, entryId, Versions.fromIfMatch(ifMatch)));
    }

    @Operation(summary = "Close the sheet", description = "The round is over; the bills are free for another sheet. "
            + "If-Match = the version. Needs payment.collection.manage.")
    @ApiResponse(responseCode = "200", description = "Closed")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PAYMENT_COLLECTION_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, PAYMENT_COLLECTION_NOT_OPEN")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PostMapping("/{id}/close")
    @RequiresPermission(MANAGE)
    ResponseEntity<CollectionSheetDetailResponse> close(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        return ok(service.close(id, Versions.fromIfMatch(ifMatch)));
    }

    @Operation(summary = "Cancel an open sheet", description = "With a reason, and only while no collection is noted "
            + "on it. If-Match = the version. Needs payment.collection.manage.")
    @ApiResponse(responseCode = "200", description = "Cancelled")
    @ApiResponse(responseCode = "400", description = "PAYMENT_COLLECTION_REASON_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PAYMENT_COLLECTION_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, PAYMENT_COLLECTION_NOT_OPEN, "
            + "PAYMENT_COLLECTION_HAS_ENTRIES")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PostMapping(path = "/{id}/cancel", consumes = MediaType.APPLICATION_JSON_VALUE)
    @RequiresPermission(MANAGE)
    ResponseEntity<CollectionSheetDetailResponse> cancel(@PathVariable UUID id, @Valid @RequestBody CancelCollectionSheetRequest r,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        return ok(service.cancel(id, r, Versions.fromIfMatch(ifMatch)));
    }

    private static ResponseEntity<CollectionSheetDetailResponse> ok(CollectionSheetDetailResponse d) {
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(d.version())).body(d);
    }
}
