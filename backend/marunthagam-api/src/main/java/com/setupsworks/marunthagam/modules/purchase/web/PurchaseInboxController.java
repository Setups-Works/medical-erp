package com.setupsworks.marunthagam.modules.purchase.web;

import java.io.IOException;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.purchase.service.PurchaseInboxIntake;
import com.setupsworks.marunthagam.modules.purchase.service.PurchaseInboxService;
import com.setupsworks.marunthagam.modules.purchase.service.PurchaseInboxService.InboxBill;
import com.setupsworks.marunthagam.modules.purchase.service.PurchaseInboxService.InboxPage;
import com.setupsworks.marunthagam.modules.purchase.service.PurchaseInboxService.InboxSettings;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.ContentDisposition;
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
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Supplier bills received by email (/purchase/inbox, PUR-21). Permission in the service. */
@RestController
@RequestMapping(path = "/api/v1", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Purchase inbox", description = "Distributor bills received by email, drafts to review.")
class PurchaseInboxController {

    record InboxSettingsRequest(@NotNull(message = "Choose a branch.") UUID branchId, Boolean newAddress) {
    }

    record InboxReviewRequest(@NotNull(message = "Choose a supplier.") UUID supplierId,
            @Size(max = 40) String invoiceNo, LocalDate invoiceDate) {
    }

    record InboxReceived(int bills) {
    }

    private final PurchaseInboxService service;
    private final PurchaseInboxIntake intake;

    PurchaseInboxController(PurchaseInboxService service, PurchaseInboxIntake intake) {
        this.service = service;
        this.intake = intake;
    }

    @Operation(summary = "The business's private bill address and the branch its drafts go to")
    @ApiResponse(responseCode = "200", description = "address is empty until set up")
    @GetMapping("/purchase-inbox")
    InboxSettings getPurchaseInbox() {
        return service.settings();
    }

    @Operation(summary = "Set up or change the bill address")
    @ApiResponse(responseCode = "200", description = "Saved")
    @ApiResponse(responseCode = "400", description = "PURCHASE_BRANCH_INVALID")
    @PutMapping(path = "/purchase-inbox", consumes = MediaType.APPLICATION_JSON_VALUE)
    InboxSettings savePurchaseInbox(@Valid @RequestBody InboxSettingsRequest r) {
        return service.save(r.branchId(), Boolean.TRUE.equals(r.newAddress()));
    }

    @Operation(summary = "Bills received by email, newest first")
    @ApiResponse(responseCode = "200", description = "One page")
    @GetMapping("/purchase-inbox/bills")
    InboxPage listInboxBills(@RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(status, page, size);
    }

    @Operation(summary = "One received bill")
    @ApiResponse(responseCode = "200", description = "ETag = its version")
    @ApiResponse(responseCode = "404", description = "PURCHASE_INBOX_BILL_NOT_FOUND")
    @GetMapping("/purchase-inbox/bills/{id}")
    InboxBill getInboxBill(@PathVariable UUID id) {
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
                                java.nio.charset.StandardCharsets.UTF_8).build().toString())
                .body(file.bytes());
    }

    @Operation(summary = "Choose the supplier (and number, date) and try to draft the purchase",
            description = "If-Match: the bill's version. The bill says why when there is still no draft.")
    @ApiResponse(responseCode = "200", description = "DRAFTED, or NEEDS_REVIEW with reasons")
    @ApiResponse(responseCode = "409", description = "PURCHASE_INBOX_STATUS_CONFLICT, COMMON_VERSION_CONFLICT")
    @PostMapping(path = "/purchase-inbox/bills/{id}/review", consumes = MediaType.APPLICATION_JSON_VALUE)
    InboxBill reviewInboxBill(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody InboxReviewRequest r) {
        return service.review(id, r.supplierId(), r.invoiceNo(), r.invoiceDate(), Versions.fromIfMatch(ifMatch));
    }

    @Operation(summary = "Set a bill aside", description = "If-Match: the bill's version.")
    @ApiResponse(responseCode = "200", description = "DISMISSED")
    @ApiResponse(responseCode = "409", description = "PURCHASE_INBOX_STATUS_CONFLICT, COMMON_VERSION_CONFLICT")
    @PostMapping("/purchase-inbox/bills/{id}/dismiss")
    InboxBill dismissInboxBill(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        return service.dismiss(id, Versions.fromIfMatch(ifMatch));
    }

    @Operation(summary = "The mail provider posts a received email here",
            description = "multipart: email = the raw MIME message; recipient (optional). Header "
                    + "X-Meno-Inbound-Secret. 404 for a wrong secret or an unknown address, so neither can be probed.")
    @SecurityRequirements
    @ApiResponse(responseCode = "202", description = "Kept")
    @PostMapping(path = "/public/purchase-inbox/mail", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.ACCEPTED)
    InboxReceived receivePurchaseMail(
            @RequestHeader(value = "X-Meno-Inbound-Secret", required = false) String secret,
            @RequestParam(required = false) String recipient, @RequestPart("email") MultipartFile email)
            throws IOException {
        return new InboxReceived(intake.receive(secret, recipient, email.getBytes()));
    }
}
