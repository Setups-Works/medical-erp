package com.setupsworks.marunthagam.modules.payment.web;

import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.payment.domain.SupplierPaymentStatus;
import com.setupsworks.marunthagam.modules.payment.service.SupplierPaymentService;
import com.setupsworks.marunthagam.modules.payment.service.SupplierPaymentService.Created;
import com.setupsworks.marunthagam.modules.payment.service.SupplierPaymentService.NewAllocation;
import com.setupsworks.marunthagam.modules.payment.service.SupplierPaymentService.NewPaymentRequest;
import com.setupsworks.marunthagam.modules.payment.service.SupplierPaymentService.Options;
import com.setupsworks.marunthagam.modules.payment.service.SupplierPaymentService.PaymentPage;
import com.setupsworks.marunthagam.modules.payment.service.SupplierPaymentService.PaymentView;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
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

/** Supplier payments (/finance/payments, ACC-02). Permissions are checked in the service; tenant from the token only. */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/supplier-payments", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Supplier payments", description = "Record payments to suppliers, allocate them to bills, track cheques and reverse a wrong payment.")
class SupplierPaymentController {

    private static final String NO_CONTROL = "[^\\p{Cntrl}]*";
    private static final String KEY = "[A-Za-z0-9._:-]{8,64}";
    private static final String MONEY = "[0-9]{1,14}(\\.[0-9]{1,4})?";
    private static final String MODE = "[A-Z0-9]{1,10}";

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
    Options options() {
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
    PaymentPage listPayments(@RequestParam(required = false) UUID supplierId,
            @RequestParam(required = false) SupplierPaymentStatus status,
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
    ResponseEntity<PaymentView> getPayment(@PathVariable UUID id) {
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
    ResponseEntity<PaymentView> recordPayment(
            @RequestHeader(value = "Idempotency-Key") @Pattern(regexp = KEY) String idempotencyKey,
            @Valid @RequestBody NewSupplierPaymentRequest r) {
        Created c = service.create(new NewPaymentRequest(r.supplierId(), r.branchId(), r.paymentDate(), r.amount(),
                r.modeCode(), r.reference(), r.chequeNo(), r.chequeDate(), r.chequeBank(),
                r.allocations() == null ? List.of() : r.allocations().stream()
                        .map(a -> new NewAllocation(a.invoiceId(), a.amount())).toList()), idempotencyKey);
        PaymentView p = c.payment();
        ResponseEntity.BodyBuilder res = ResponseEntity.created(URI.create("/api/v1/supplier-payments/" + p.id()))
                .header(HttpHeaders.ETAG, Versions.etag(p.version()));
        if (c.replayed()) {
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
    ResponseEntity<PaymentView> clear(@PathVariable UUID id,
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
    ResponseEntity<PaymentView> reverse(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody ReversePaymentRequest r) {
        return ok(service.reverse(id, Versions.fromIfMatch(ifMatch), r.reason()));
    }

    private static ResponseEntity<PaymentView> ok(PaymentView p) {
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(p.version())).body(p);
    }

    /** Limits follow supplier_payment (V202612171500); the bill count limit is configuration, checked in the service. */
    @Schema(name = "RecordSupplierPaymentRequest")
    record NewSupplierPaymentRequest(
            @NotNull UUID supplierId,
            @NotNull UUID branchId,
            @NotNull LocalDate paymentDate,
            @NotNull @Pattern(regexp = MONEY, message = "Use an amount with up to 4 decimals, like 1250.50.") String amount,
            @NotBlank @Pattern(regexp = MODE) String modeCode,
            @Size(max = 200) @Pattern(regexp = NO_CONTROL) String reference,
            @Size(max = 40) @Pattern(regexp = NO_CONTROL) String chequeNo,
            LocalDate chequeDate,
            @Size(max = 100) @Pattern(regexp = NO_CONTROL) String chequeBank,
            @Valid @Size(max = 1000) List<SupplierPaymentAllocationRequest> allocations) {
    }

    @Schema(name = "SupplierPaymentAllocationRequest")
    record SupplierPaymentAllocationRequest(
            @NotNull UUID invoiceId,
            @NotNull @Pattern(regexp = MONEY, message = "Use an amount with up to 4 decimals, like 1250.50.") String amount) {
    }

    @Schema(name = "ReverseSupplierPaymentRequest")
    record ReversePaymentRequest(@NotBlank @Size(max = 200) @Pattern(regexp = NO_CONTROL) String reason) {
    }
}
