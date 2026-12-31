package com.setupsworks.marunthagam.modules.payment.web;

import java.net.URI;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.payment.dto.request.RecordSupplierPaymentRequest;
import com.setupsworks.marunthagam.modules.payment.dto.request.ReverseSupplierPaymentRequest;
import com.setupsworks.marunthagam.modules.payment.dto.request.SettlementStatusFilter;
import com.setupsworks.marunthagam.modules.payment.dto.response.SupplierPaymentDetailResponse;
import com.setupsworks.marunthagam.modules.payment.dto.response.SupplierPaymentOptionsResponse;
import com.setupsworks.marunthagam.modules.payment.dto.response.SupplierPaymentPageResponse;
import com.setupsworks.marunthagam.modules.payment.service.SupplierPaymentService;
import com.setupsworks.marunthagam.modules.payment.service.SupplierPaymentService.Recorded;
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

/** Supplier payments (/finance/payments, ACC-02). Permissions are checked here; tenant from the token only. */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/supplier-payments", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Supplier payments", description = "Record payments to suppliers, allocate them to bills, track cheques and reverse a wrong payment.")
class SupplierPaymentController {

    private static final String VIEW = "payment.supplier.view";
    private static final String MANAGE = "payment.supplier.manage";
    private static final String KEY = "[A-Za-z0-9._:-]{8,64}";

    private final SupplierPaymentService service;

    SupplierPaymentController(SupplierPaymentService service) {
        this.service = service;
    }

    @Operation(operationId = "supplierPaymentOptions", summary = "What the Record payment form offers",
            description = "The tenant's active payment modes (from the document masters, never a fixed list), its "
                    + "branches, the limits and whether the master marks cheque modes. Needs payment.supplier.view or .manage.")
    @ApiResponse(responseCode = "200", description = "Options")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/options")
    @RequiresPermission({VIEW, MANAGE})
    SupplierPaymentOptionsResponse options() {
        return service.options();
    }

    @Operation(operationId = "listSupplierPayments", summary = "Supplier payments (page envelope with totals)",
            description = "Newest payment date first. status is RECORDED, CLEARED or REVERSED; q searches the number, "
                    + "the reference and the cheque number (2+ characters); from / to (yyyy-MM-dd, inclusive) filter "
                    + "on the payment date. totals count the filter WITHOUT its status, so the tabs always show every "
                    + "status; paid and onAccount leave reversed payments out. Money is text with 4 decimals.")
    @ApiResponse(responseCode = "200", description = "One page of payments")
    @ApiResponse(responseCode = "400", description = "PAYMENT_SEARCH_TOO_SHORT, PAYMENT_DATE_RANGE_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    @RequiresPermission({VIEW, MANAGE})
    SupplierPaymentPageResponse listPayments(@RequestParam(required = false) UUID supplierId,
            @RequestParam(required = false) SettlementStatusFilter status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(supplierId, status, from, to, q, page, size);
    }

    @Operation(operationId = "getSupplierPayment", summary = "One supplier payment with its allocations",
            description = "ETag = its version (send it back in If-Match to mark it cleared or reverse it).")
    @ApiResponse(responseCode = "200", description = "The payment")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PAYMENT_NOT_FOUND (also another tenant's)")
    @GetMapping("/{id}")
    @RequiresPermission({VIEW, MANAGE})
    ResponseEntity<SupplierPaymentDetailResponse> getPayment(@PathVariable UUID id) {
        return ok(service.get(id));
    }

    @Operation(operationId = "recordSupplierPayment", summary = "Record a payment to a supplier",
            description = "Needs payment.supplier.manage. Idempotency-Key (8-64 of letters, digits . _ : -) is "
                    + "required: a retry with the same key and content returns the original payment (201 with "
                    + "Idempotent-Replayed: true); the same key with different content is 422 "
                    + "COMMON_IDEMPOTENCY_MISMATCH. amount and each allocation are text with up to 4 decimals above 0; "
                    + "the allocations add up to at most the amount, the rest stays on account. Each allocation must "
                    + "be a POSTED bill of this supplier and branch with at least that much still open (the same "
                    + "maths as the Supplier outstanding page). A recorded payment cannot be edited: reverse it. "
                    + "The number comes from the branch's PAY series. RULES (builder's, Prakalya to confirm).")
    @ApiResponse(responseCode = "201", description = "Recorded; ETag = its version, Location = the payment")
    @ApiResponse(responseCode = "400", description = "COMMON_VALIDATION_FAILED (field errors)")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PAYMENT_SUPPLIER_NOT_FOUND, PAYMENT_BRANCH_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "TENANCY_NUMBER_SERIES_MISSING / _INACTIVE / _EXHAUSTED")
    @ApiResponse(responseCode = "422", description = "PAYMENT_OVER_ALLOCATED, PAYMENT_ALLOCATION_EXCEEDS_OPEN, "
            + "PAYMENT_INVOICE_INVALID, PAYMENT_INVOICE_BRANCH_MISMATCH, PAYMENT_DUPLICATE_INVOICE, "
            + "PAYMENT_MODE_UNKNOWN, PAYMENT_CHEQUE_INVALID, PAYMENT_DATE_INVALID, PAYMENT_NO_FINANCIAL_YEAR, "
            + "COMMON_IDEMPOTENCY_MISMATCH")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @RequiresPermission(MANAGE)
    ResponseEntity<SupplierPaymentDetailResponse> recordPayment(
            @RequestHeader(value = "Idempotency-Key") @Pattern(regexp = KEY) String idempotencyKey,
            @Valid @RequestBody RecordSupplierPaymentRequest r) {
        Recorded recorded = service.record(r, idempotencyKey);
        SupplierPaymentDetailResponse p = recorded.payment();
        ResponseEntity.BodyBuilder res = ResponseEntity.created(URI.create("/api/v1/supplier-payments/" + p.id()))
                .header(HttpHeaders.ETAG, Versions.etag(p.version()));
        if (recorded.replayed()) {
            res.header("Idempotent-Replayed", "true");
        }
        return res.body(p);
    }

    @Operation(operationId = "clearSupplierPayment", summary = "Mark a recorded cheque as cleared",
            description = "Needs payment.supplier.manage. If-Match: its version. Only a RECORDED payment that has "
                    + "cheque details; a post-dated cheque stops being pending clearance.")
    @ApiResponse(responseCode = "200", description = "Cleared; ETag = the new version")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PAYMENT_NOT_FOUND (also another tenant's)")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, PAYMENT_STATE_INVALID")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PostMapping("/{id}/clear")
    @RequiresPermission(MANAGE)
    ResponseEntity<SupplierPaymentDetailResponse> clear(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        return ok(service.clear(id, Versions.fromIfMatch(ifMatch)));
    }

    @Operation(operationId = "reverseSupplierPayment", summary = "Reverse a payment (final)",
            description = "Needs payment.supplier.manage. If-Match: its version. reason (1-200) is required. A "
                    + "RECORDED or CLEARED payment becomes REVERSED and stops counting on the supplier ledger and "
                    + "outstanding pages; it cannot be un-reversed (record a new payment instead).")
    @ApiResponse(responseCode = "200", description = "Reversed; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "COMMON_VALIDATION_FAILED")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PAYMENT_NOT_FOUND (also another tenant's)")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, PAYMENT_STATE_INVALID")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PostMapping(path = "/{id}/reverse", consumes = MediaType.APPLICATION_JSON_VALUE)
    @RequiresPermission(MANAGE)
    ResponseEntity<SupplierPaymentDetailResponse> reverse(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody ReverseSupplierPaymentRequest r) {
        return ok(service.reverse(id, Versions.fromIfMatch(ifMatch), r.reason()));
    }

    private static ResponseEntity<SupplierPaymentDetailResponse> ok(SupplierPaymentDetailResponse p) {
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(p.version())).body(p);
    }
}
