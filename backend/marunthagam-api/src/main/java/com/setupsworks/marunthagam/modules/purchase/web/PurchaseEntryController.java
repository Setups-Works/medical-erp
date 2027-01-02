package com.setupsworks.marunthagam.modules.purchase.web;

import java.net.URI;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.purchase.dto.request.PurchaseEntryRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.request.PurchaseReverseRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.response.PurchaseEntryDetailResponse;
import com.setupsworks.marunthagam.modules.purchase.service.PurchaseEntryService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Entering, posting and reversing purchase invoices. Permissions are checked here; tenant from the token only. */
@RestController
@RequestMapping(path = "/api/v1/purchase-invoices", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Purchase entry", description = "Enter, post and reverse a purchase invoice.")
@RequiresPermission("purchase.invoice.view")
class PurchaseEntryController {

    private final PurchaseEntryService service;

    PurchaseEntryController(PurchaseEntryService service) {
        this.service = service;
    }

    @Operation(summary = "Enter a purchase invoice as a draft", description = "Send an Idempotency-Key.")
    @ApiResponse(responseCode = "201", description = "Saved")
    @ApiResponse(responseCode = "200", description = "Replay of the same Idempotency-Key")
    @ApiResponse(responseCode = "409", description = "PURCHASE_DUPLICATE_SUPPLIER_INVOICE")
    @RequiresPermission("purchase.invoice.create")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<PurchaseEntryDetailResponse> createPurchaseInvoice(
            @RequestHeader(name = "Idempotency-Key", required = false) UUID idempotencyKey,
            @Valid @RequestBody PurchaseEntryRequest r) {
        var saved = service.create(r, idempotencyKey);
        var builder = saved.replayed() ? ResponseEntity.ok()
                : ResponseEntity.created(URI.create("/api/v1/purchase-invoices/" + saved.invoice().id()));
        return builder.header(HttpHeaders.ETAG, Versions.etag(saved.invoice().version())).body(saved.invoice());
    }

    @Operation(summary = "One purchase invoice with its lines")
    @ApiResponse(responseCode = "200", description = "ETag = its version")
    @ApiResponse(responseCode = "404", description = "PURCHASE_INVOICE_NOT_FOUND")
    @GetMapping("/{id}")
    ResponseEntity<PurchaseEntryDetailResponse> getPurchaseInvoice(@PathVariable UUID id) {
        return tagged(service.get(id));
    }

    @Operation(summary = "Post a draft into stock", description = "If-Match: its version.")
    @ApiResponse(responseCode = "200", description = "Posted")
    @ApiResponse(responseCode = "409", description = "PURCHASE_STATUS_CONFLICT, COMMON_VERSION_CONFLICT")
    @RequiresPermission("purchase.invoice.post")
    @PostMapping("/{id}/post")
    ResponseEntity<PurchaseEntryDetailResponse> postPurchaseInvoice(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        return tagged(service.post(id, Versions.fromIfMatch(ifMatch)));
    }

    @Operation(summary = "Reverse a posted invoice", description = "If-Match: its version.")
    @ApiResponse(responseCode = "200", description = "Reversed")
    @ApiResponse(responseCode = "409", description = "INVENTORY_STOCK_ALREADY_USED, PURCHASE_STATUS_CONFLICT")
    @RequiresPermission("purchase.invoice.reverse")
    @PostMapping(path = "/{id}/reverse", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<PurchaseEntryDetailResponse> reversePurchaseInvoice(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody PurchaseReverseRequest r) {
        return ResponseEntity.ok().body(service.reverse(id, r, Versions.fromIfMatch(ifMatch)));
    }

    private static ResponseEntity<PurchaseEntryDetailResponse> tagged(PurchaseEntryDetailResponse d) {
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(d.version())).body(d);
    }
}
