package com.setupsworks.marunthagam.modules.accounting.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.accounting.service.PartyAdjustmentService;
import com.setupsworks.marunthagam.modules.accounting.service.PartyAdjustmentService.Available;
import com.setupsworks.marunthagam.modules.accounting.service.PartyAdjustmentService.Created;
import com.setupsworks.marunthagam.modules.accounting.service.PartyAdjustmentService.Page;
import com.setupsworks.marunthagam.modules.accounting.service.PartyAdjustmentService.View;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.format.annotation.DateTimeFormat;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Contra vouchers and interest debit notes (PTY-25, PTY-29). Permissions in the service; tenant from the token only. */
@RestController
@RequestMapping(path = "/api/v1/accounting/party-adjustments", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Party adjustments", description = "Contra vouchers for a business that is both customer and supplier, and "
        + "interest debit notes on overdue invoices. Both are off until their setting is on; a posted document is only reversed.")
class PartyAdjustmentController {

    record ContraRequest(@NotNull(message = "Choose the business.") UUID partyId, UUID branchId,
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @NotBlank(message = "Enter the amount.") @Size(max = 20) String amount,
            @Size(max = 200) String narration) {
    }

    record InterestNoteRequest(@NotNull(message = "Choose the customer.") UUID customerId, UUID branchId,
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOf, @Size(max = 200) String narration) {
    }

    record ReverseRequest(@NotBlank(message = "Say why it is reversed.") @Size(max = 200) String reason) {
    }

    private final PartyAdjustmentService service;

    PartyAdjustmentController(PartyAdjustmentService service) {
        this.service = service;
    }

    @Operation(summary = "Contra vouchers and interest notes, newest first", description = "Up to 200. Needs accounting.adjustment.view.")
    @ApiResponse(responseCode = "200", description = "The documents")
    @GetMapping
    Page list(@RequestParam(required = false) @Pattern(regexp = "CONTRA|INTEREST_NOTE") String kind,
            @RequestParam(required = false) UUID customerId) {
        return service.list(kind, customerId);
    }

    @Operation(summary = "One contra voucher or interest note")
    @ApiResponse(responseCode = "200", description = "The document")
    @ApiResponse(responseCode = "404", description = "ACCOUNTING_ADJUSTMENT_NOT_FOUND (also another business's)")
    @GetMapping("/{id}")
    View get(@PathVariable UUID id) {
        return service.get(id);
    }

    @Operation(summary = "How much of a linked business's balances can still be set off", description = "partyId is the customer or the supplier record.")
    @ApiResponse(responseCode = "200", description = "Both balances and what is left to set off")
    @ApiResponse(responseCode = "404", description = "ACCOUNTING_CONTRA_NOT_LINKED")
    @GetMapping("/contra-available")
    Available available(@RequestParam UUID partyId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate asOf) {
        return service.available(partyId, asOf);
    }

    @Operation(summary = "Post a contra voucher", description = "Dr the supplier's ledger, Cr the customer's. Idempotency-Key replays "
            + "return the first voucher with 200.")
    @ApiResponse(responseCode = "201", description = "Posted")
    @ApiResponse(responseCode = "422", description = "ACCOUNTING_CONTRA_OFF, ACCOUNTING_CONTRA_EXCEEDS, ACCOUNTING_AMOUNT_INVALID, "
            + "ACCOUNTING_DATE_INVALID, ACCOUNTING_NO_FINANCIAL_YEAR, COMMON_IDEMPOTENCY_MISMATCH")
    @ApiResponse(responseCode = "404", description = "ACCOUNTING_CONTRA_NOT_LINKED")
    @PostMapping(path = "/contra", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<View> contra(@Valid @RequestBody ContraRequest r,
            @RequestHeader(name = "Idempotency-Key", required = false) @Pattern(regexp = "[A-Za-z0-9._:-]{8,64}") String key) {
        return respond(service.contra(r.partyId(), r.branchId(), r.date(), r.amount(), r.narration(), key));
    }

    @Operation(summary = "Issue an interest debit note", description = "Charges the interest on overdue invoices that earlier notes have not billed.")
    @ApiResponse(responseCode = "201", description = "Posted")
    @ApiResponse(responseCode = "422", description = "ACCOUNTING_INTEREST_NOTE_OFF, ACCOUNTING_INTEREST_NOTHING_NEW, REPORTING_INTEREST_OFF, "
            + "REPORTING_INTEREST_NOT_SET, ACCOUNTING_DATE_INVALID, ACCOUNTING_NO_FINANCIAL_YEAR, COMMON_IDEMPOTENCY_MISMATCH")
    @PostMapping(path = "/interest-notes", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<View> interestNote(@Valid @RequestBody InterestNoteRequest r,
            @RequestHeader(name = "Idempotency-Key", required = false) @Pattern(regexp = "[A-Za-z0-9._:-]{8,64}") String key) {
        return respond(service.interestNote(r.customerId(), r.branchId(), r.asOf(), r.narration(), key));
    }

    @Operation(summary = "Reverse a contra voucher or interest note", description = "Posts the mirror voucher; the document stays, marked reversed.")
    @ApiResponse(responseCode = "200", description = "The reversed document")
    @ApiResponse(responseCode = "409", description = "ACCOUNTING_ADJUSTMENT_REVERSED")
    @PostMapping(path = "/{id}/reverse", consumes = MediaType.APPLICATION_JSON_VALUE)
    View reverse(@PathVariable UUID id, @Valid @RequestBody ReverseRequest r) {
        return service.reverse(id, r.reason());
    }

    private static ResponseEntity<View> respond(Created c) {
        return ResponseEntity.status(c.replayed() ? HttpStatus.OK : HttpStatus.CREATED)
                .header(HttpHeaders.LOCATION, "/api/v1/accounting/party-adjustments/" + c.view().id()).body(c.view());
    }
}
