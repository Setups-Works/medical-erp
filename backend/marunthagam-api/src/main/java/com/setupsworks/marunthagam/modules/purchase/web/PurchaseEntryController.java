package com.setupsworks.marunthagam.modules.purchase.web;

import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.purchase.service.PurchaseEntryService;
import com.setupsworks.marunthagam.modules.purchase.service.PurchaseEntryService.PurchaseEntry;
import com.setupsworks.marunthagam.modules.purchase.service.PurchaseEntryService.PurchaseEntryDetail;
import com.setupsworks.marunthagam.modules.purchase.service.PurchaseEntryService.PurchaseLineInput;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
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
import org.springframework.web.bind.annotation.RestController;

/** Entering, posting and reversing purchase invoices. Permissions in the service; tenant from the token only. */
@RestController
@RequestMapping(path = "/api/v1/purchase-invoices", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Purchase entry", description = "Enter, post and reverse a purchase invoice.")
class PurchaseEntryController {

    record PurchaseEntryLineRequest(@NotNull(message = "Choose a medicine.") UUID itemId,
            @NotBlank(message = "Enter the batch number.") @Size(max = 40) String batchNo,
            @NotBlank(message = "Enter the expiry.") @Size(max = 7) String expiry,
            @NotBlank(message = "Enter the quantity.") @Size(max = 14) String qty, @Size(max = 14) String freeQty,
            @NotBlank(message = "Enter the rate.") @Size(max = 14) String rate,
            @NotBlank(message = "Enter the MRP.") @Size(max = 14) String mrp, @Size(max = 14) String ptr,
            @Size(max = 14) String pts, @Size(max = 14) String sellingRate, @Size(max = 6) String schemePct,
            @Size(max = 6) String discountPct, @Size(max = 6) String cashDiscountPct,
            @Size(max = 6) String specialDiscountPct) {

        PurchaseLineInput input() {
            return new PurchaseLineInput(itemId, batchNo, expiry, qty, freeQty, rate, mrp, ptr, pts, sellingRate,
                    schemePct, discountPct, cashDiscountPct, specialDiscountPct);
        }
    }

    record PurchaseEntryRequest(@NotNull(message = "Choose a supplier.") UUID supplierId, UUID branchId,
            @NotBlank(message = "Enter the supplier's invoice number.") @Size(max = 40) String supplierInvoiceNo,
            @NotNull(message = "Enter the invoice date.") LocalDate supplierInvoiceDate,
            @Size(max = 500) String notes, @Size(max = 12) String freight, @Size(max = 12) String otherCharges,
            @NotEmpty(message = "Add at least one line.") @Size(max = 500) List<@Valid PurchaseEntryLineRequest> lines) {
    }

    record PurchaseReverseRequest(@NotBlank(message = "Say why.") @Size(max = 200) String reason) {
    }

    private final PurchaseEntryService service;

    PurchaseEntryController(PurchaseEntryService service) {
        this.service = service;
    }

    @Operation(summary = "Enter a purchase invoice as a draft", description = "Send an Idempotency-Key.")
    @ApiResponse(responseCode = "201", description = "Saved")
    @ApiResponse(responseCode = "200", description = "Replay of the same Idempotency-Key")
    @ApiResponse(responseCode = "409", description = "PURCHASE_DUPLICATE_SUPPLIER_INVOICE")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<PurchaseEntryDetail> createPurchaseInvoice(
            @RequestHeader(name = "Idempotency-Key", required = false) UUID idempotencyKey,
            @Valid @RequestBody PurchaseEntryRequest r) {
        var saved = service.create(new PurchaseEntry(r.supplierId(), r.branchId(), r.supplierInvoiceNo(),
                r.supplierInvoiceDate(), r.notes(), r.freight(), r.otherCharges(), r.lines().stream().map(PurchaseEntryLineRequest::input).toList()),
                idempotencyKey);
        var builder = saved.replayed() ? ResponseEntity.ok()
                : ResponseEntity.created(URI.create("/api/v1/purchase-invoices/" + saved.invoice().id()));
        return builder.header(HttpHeaders.ETAG, Versions.etag(saved.invoice().version())).body(saved.invoice());
    }

    @Operation(summary = "One purchase invoice with its lines")
    @ApiResponse(responseCode = "200", description = "ETag = its version")
    @ApiResponse(responseCode = "404", description = "PURCHASE_INVOICE_NOT_FOUND")
    @GetMapping("/{id}")
    ResponseEntity<PurchaseEntryDetail> getPurchaseInvoice(@PathVariable UUID id) {
        return tagged(service.get(id));
    }

    @Operation(summary = "Post a draft into stock", description = "If-Match: its version.")
    @ApiResponse(responseCode = "200", description = "Posted")
    @ApiResponse(responseCode = "409", description = "PURCHASE_STATUS_CONFLICT, COMMON_VERSION_CONFLICT")
    @PostMapping("/{id}/post")
    ResponseEntity<PurchaseEntryDetail> postPurchaseInvoice(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        return tagged(service.post(id, Versions.fromIfMatch(ifMatch)));
    }

    @Operation(summary = "Reverse a posted invoice", description = "If-Match: its version.")
    @ApiResponse(responseCode = "200", description = "Reversed")
    @ApiResponse(responseCode = "409", description = "INVENTORY_STOCK_ALREADY_USED, PURCHASE_STATUS_CONFLICT")
    @PostMapping(path = "/{id}/reverse", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<PurchaseEntryDetail> reversePurchaseInvoice(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody PurchaseReverseRequest r) {
        return ResponseEntity.ok().body(service.reverse(id, r.reason(), Versions.fromIfMatch(ifMatch)));
    }

    private static ResponseEntity<PurchaseEntryDetail> tagged(PurchaseEntryDetail d) {
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(d.version())).body(d);
    }
}
