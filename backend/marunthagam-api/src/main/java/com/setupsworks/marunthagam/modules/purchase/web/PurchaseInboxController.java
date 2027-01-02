package com.setupsworks.marunthagam.modules.purchase.web;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.purchase.dto.request.InboxReviewRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.request.InboxSettingsRequest;
import com.setupsworks.marunthagam.modules.purchase.dto.response.InboxBillResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.InboxPageResponse;
import com.setupsworks.marunthagam.modules.purchase.dto.response.InboxSettingsResponse;
import com.setupsworks.marunthagam.modules.purchase.service.PurchaseInboxService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.Valid;

import org.springframework.http.ContentDisposition;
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

/** Supplier bills received by email (/purchase/inbox, PUR-21). Permission is checked here. */
@RestController
@RequestMapping(path = "/api/v1", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Purchase inbox", description = "Distributor bills received by email, drafts to review.")
@RequiresPermission("purchase.inbox.manage")
class PurchaseInboxController {

    private final PurchaseInboxService service;

    PurchaseInboxController(PurchaseInboxService service) {
        this.service = service;
    }

    @Operation(summary = "The business's private bill address and the branch its drafts go to")
    @ApiResponse(responseCode = "200", description = "address is empty until set up")
    @GetMapping("/purchase-inbox")
    InboxSettingsResponse getPurchaseInbox() {
        return service.settings();
    }

    @Operation(summary = "Set up or change the bill address")
    @ApiResponse(responseCode = "200", description = "Saved")
    @ApiResponse(responseCode = "400", description = "PURCHASE_BRANCH_INVALID")
    @PutMapping(path = "/purchase-inbox", consumes = MediaType.APPLICATION_JSON_VALUE)
    InboxSettingsResponse savePurchaseInbox(@Valid @RequestBody InboxSettingsRequest r) {
        return service.save(r);
    }

    @Operation(summary = "Bills received by email, newest first")
    @ApiResponse(responseCode = "200", description = "One page")
    @GetMapping("/purchase-inbox/bills")
    InboxPageResponse listInboxBills(@RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(status, page, size);
    }

    @Operation(summary = "One received bill")
    @ApiResponse(responseCode = "200", description = "ETag = its version")
    @ApiResponse(responseCode = "404", description = "PURCHASE_INBOX_BILL_NOT_FOUND")
    @GetMapping("/purchase-inbox/bills/{id}")
    InboxBillResponse getInboxBill(@PathVariable UUID id) {
        return service.get(id);
    }

    @Operation(summary = "The received file")
    @ApiResponse(responseCode = "200", description = "The bytes")
    @ApiResponse(responseCode = "404", description = "PURCHASE_INBOX_BILL_NOT_FOUND")
    @GetMapping(path = "/purchase-inbox/bills/{id}/file", produces = { "application/pdf", "text/csv" })
    ResponseEntity<byte[]> getInboxBillFile(@PathVariable UUID id) {
        var file = service.file(id);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(file.info().kind().contentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(file.info().originalName(),
                                StandardCharsets.UTF_8).build().toString())
                .body(file.bytes());
    }

    @Operation(summary = "Choose the supplier (and number, date) and try to draft the purchase",
            description = "If-Match: the bill's version. The bill says why when there is still no draft.")
    @ApiResponse(responseCode = "200", description = "DRAFTED, or NEEDS_REVIEW with reasons")
    @ApiResponse(responseCode = "409", description = "PURCHASE_INBOX_STATUS_CONFLICT, COMMON_VERSION_CONFLICT")
    @PostMapping(path = "/purchase-inbox/bills/{id}/review", consumes = MediaType.APPLICATION_JSON_VALUE)
    InboxBillResponse reviewInboxBill(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody InboxReviewRequest r) {
        return service.review(id, r, Versions.fromIfMatch(ifMatch));
    }

    @Operation(summary = "Set a bill aside", description = "If-Match: the bill's version.")
    @ApiResponse(responseCode = "200", description = "DISMISSED")
    @ApiResponse(responseCode = "409", description = "PURCHASE_INBOX_STATUS_CONFLICT, COMMON_VERSION_CONFLICT")
    @PostMapping("/purchase-inbox/bills/{id}/dismiss")
    InboxBillResponse dismissInboxBill(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        return service.dismiss(id, Versions.fromIfMatch(ifMatch));
    }
}
