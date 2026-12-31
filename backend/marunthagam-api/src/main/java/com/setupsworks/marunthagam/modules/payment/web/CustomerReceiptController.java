package com.setupsworks.marunthagam.modules.payment.web;

import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.payment.dto.request.RecordCustomerReceiptRequest;
import com.setupsworks.marunthagam.modules.payment.dto.request.ReverseCustomerReceiptRequest;
import com.setupsworks.marunthagam.modules.payment.dto.request.SettlementStatusFilter;
import com.setupsworks.marunthagam.modules.payment.dto.response.CollectionCustomerResponse;
import com.setupsworks.marunthagam.modules.payment.dto.response.CollectionInvoiceResponse;
import com.setupsworks.marunthagam.modules.payment.dto.response.CustomerReceiptDetailResponse;
import com.setupsworks.marunthagam.modules.payment.dto.response.CustomerReceiptOptionsResponse;
import com.setupsworks.marunthagam.modules.payment.dto.response.CustomerReceiptPageResponse;
import com.setupsworks.marunthagam.modules.payment.service.CustomerReceiptService;
import com.setupsworks.marunthagam.modules.payment.service.CustomerReceiptService.Recorded;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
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

/** Customer receipts (/finance/receipts, ACC-02). Permissions are checked here (a field collector is also held to their own customers in the service); tenant from the token only. */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/customer-receipts", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Customer receipts", description = "Record receipts to customers, allocate them to invoices, track cheques and reverse a wrong payment.")
class CustomerReceiptController {

    private static final String VIEW = "payment.customer.view";
    private static final String MANAGE = "payment.customer.manage";
    private static final String COLLECT = "payment.collection.record";
    private static final String KEY = "[A-Za-z0-9._:-]{8,64}";

    private final CustomerReceiptService service;

    CustomerReceiptController(CustomerReceiptService service) {
        this.service = service;
    }

    @Operation(operationId = "customerReceiptOptions", summary = "What the Record payment form offers",
            description = "The tenant's active payment modes (from the document masters, never a fixed list), its "
                    + "branches, the limits and whether the master marks cheque modes. Needs payment.customer.view, .manage "
                    + "or payment.collection.record (their own branches).")
    @ApiResponse(responseCode = "200", description = "Options")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/options")
    @RequiresPermission({VIEW, MANAGE, COLLECT})
    CustomerReceiptOptionsResponse options() {
        return service.options();
    }

    @Operation(operationId = "collectionCustomers", summary = "The field collector's own customers (MOB-03)",
            description = "Needs payment.collection.record or payment.customer.manage. The customers of the salesman linked "
                    + "to the login; empty when the login isn't linked (office staff search all customers instead).")
    @ApiResponse(responseCode = "200", description = "Customers")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/collect/customers")
    @RequiresPermission({COLLECT, MANAGE})
    List<CollectionCustomerResponse> collectionCustomers() {
        return service.collectionCustomers();
    }

    @Operation(operationId = "collectionInvoices", summary = "A customer's open invoices at one branch (MOB-03)",
            description = "Needs payment.collection.record (own customers and branches only) or payment.customer.manage. "
                    + "Oldest due first.")
    @ApiResponse(responseCode = "200", description = "Open invoices")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "RECEIPT_SUPPLIER_NOT_FOUND, RECEIPT_BRANCH_NOT_FOUND")
    @GetMapping("/collect/customers/{customerId}/invoices")
    @RequiresPermission({COLLECT, MANAGE})
    List<CollectionInvoiceResponse> collectionInvoices(@PathVariable UUID customerId, @RequestParam UUID branchId) {
        return service.collectionInvoices(customerId, branchId);
    }

    @Operation(operationId = "listCustomerReceipts", summary = "Customer receipts (page envelope with totals)",
            description = "A field collector (payment.collection.record only) sees the receipts they recorded. Newest receipt date first. status is RECORDED, CLEARED or REVERSED; q searches the number, "
                    + "the reference and the cheque number (2+ characters); from / to (yyyy-MM-dd, inclusive) filter "
                    + "on the receipt date. totals count the filter WITHOUT its status, so the tabs always show every "
                    + "status; paid and onAccount leave reversed receipts out. Money is text with 4 decimals.")
    @ApiResponse(responseCode = "200", description = "One page of receipts")
    @ApiResponse(responseCode = "400", description = "RECEIPT_SEARCH_TOO_SHORT, RECEIPT_DATE_RANGE_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    @RequiresPermission({VIEW, MANAGE, COLLECT})
    CustomerReceiptPageResponse listReceipts(@RequestParam(required = false) UUID customerId,
            @RequestParam(required = false) SettlementStatusFilter status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(customerId, status, from, to, q, page, size);
    }

    @Operation(operationId = "getCustomerReceipt", summary = "One customer payment with its allocations",
            description = "ETag = its version (send it back in If-Match to mark it cleared or reverse it).")
    @ApiResponse(responseCode = "200", description = "The payment")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "RECEIPT_NOT_FOUND (also another tenant's)")
    @GetMapping("/{id}")
    @RequiresPermission({VIEW, MANAGE, COLLECT})
    ResponseEntity<CustomerReceiptDetailResponse> getReceipt(@PathVariable UUID id) {
        return ok(service.get(id));
    }

    @Operation(operationId = "recordCustomerReceipt", summary = "Record a receipt to a customer",
            description = "Needs payment.customer.manage, or payment.collection.record for one of the collector's "
                    + "own customers and branches. Idempotency-Key (8-64 of letters, digits . _ : -) is "
                    + "required: a retry with the same key and content returns the original payment (201 with "
                    + "Idempotent-Replayed: true); the same key with different content is 422 "
                    + "COMMON_IDEMPOTENCY_MISMATCH. amount and each allocation are text with up to 4 decimals above 0; "
                    + "the allocations add up to at most the amount, the rest stays on account. Each allocation must "
                    + "be a POSTED bill of this customer and branch with at least that much still open (the same "
                    + "maths as the Customer outstanding page). A recorded payment cannot be edited: reverse it. "
                    + "The number comes from the branch's RCT series. ")
    @ApiResponse(responseCode = "201", description = "Recorded; ETag = its version, Location = the payment")
    @ApiResponse(responseCode = "400", description = "COMMON_VALIDATION_FAILED (field errors)")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "RECEIPT_SUPPLIER_NOT_FOUND, RECEIPT_BRANCH_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "TENANCY_NUMBER_SERIES_MISSING / _INACTIVE / _EXHAUSTED")
    @ApiResponse(responseCode = "422", description = "RECEIPT_OVER_ALLOCATED, RECEIPT_ALLOCATION_EXCEEDS_OPEN, "
            + "RECEIPT_INVOICE_INVALID, RECEIPT_INVOICE_BRANCH_MISMATCH, RECEIPT_DUPLICATE_INVOICE, "
            + "RECEIPT_MODE_UNKNOWN, RECEIPT_CHEQUE_INVALID, RECEIPT_DATE_INVALID, RECEIPT_NO_FINANCIAL_YEAR, "
            + "COMMON_IDEMPOTENCY_MISMATCH")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @RequiresPermission({MANAGE, COLLECT})
    ResponseEntity<CustomerReceiptDetailResponse> recordReceipt(
            @RequestHeader(value = "Idempotency-Key") @Pattern(regexp = KEY) String idempotencyKey,
            @Valid @RequestBody RecordCustomerReceiptRequest r) {
        Recorded recorded = service.record(r, idempotencyKey);
        CustomerReceiptDetailResponse p = recorded.receipt();
        ResponseEntity.BodyBuilder res = ResponseEntity.created(URI.create("/api/v1/customer-receipts/" + p.id()))
                .header(HttpHeaders.ETAG, Versions.etag(p.version()));
        if (recorded.replayed()) {
            res.header("Idempotent-Replayed", "true");
        }
        return res.body(p);
    }

    @Operation(operationId = "clearCustomerReceipt", summary = "Mark a recorded cheque as cleared",
            description = "Needs payment.customer.manage. If-Match: its version. Only a RECORDED payment that has "
                    + "cheque details; a post-dated cheque stops being pending clearance.")
    @ApiResponse(responseCode = "200", description = "Cleared; ETag = the new version")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "RECEIPT_NOT_FOUND (also another tenant's)")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, RECEIPT_STATE_INVALID")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PostMapping("/{id}/clear")
    @RequiresPermission(MANAGE)
    ResponseEntity<CustomerReceiptDetailResponse> clear(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        return ok(service.clear(id, Versions.fromIfMatch(ifMatch)));
    }

    @Operation(operationId = "reverseCustomerReceipt", summary = "Reverse a receipt (final)",
            description = "Needs payment.customer.manage. If-Match: its version. reason (1-200) is required. A "
                    + "RECORDED or CLEARED payment becomes REVERSED and stops counting on the customer ledger and "
                    + "outstanding pages; it cannot be un-reversed (record a new payment instead).")
    @ApiResponse(responseCode = "200", description = "Reversed; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "COMMON_VALIDATION_FAILED")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "RECEIPT_NOT_FOUND (also another tenant's)")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, RECEIPT_STATE_INVALID")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PostMapping(path = "/{id}/reverse", consumes = MediaType.APPLICATION_JSON_VALUE)
    @RequiresPermission(MANAGE)
    ResponseEntity<CustomerReceiptDetailResponse> reverse(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody ReverseCustomerReceiptRequest r) {
        return ok(service.reverse(id, Versions.fromIfMatch(ifMatch), r.reason()));
    }

    private static ResponseEntity<CustomerReceiptDetailResponse> ok(CustomerReceiptDetailResponse p) {
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(p.version())).body(p);
    }
}
