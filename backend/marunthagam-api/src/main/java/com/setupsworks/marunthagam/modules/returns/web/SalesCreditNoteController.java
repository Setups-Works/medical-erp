package com.setupsworks.marunthagam.modules.returns.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.returns.service.SalesCreditNoteService;
import com.setupsworks.marunthagam.modules.returns.service.SalesCreditNoteService.Filters;
import com.setupsworks.marunthagam.modules.returns.service.SalesCreditNoteService.NoteDetail;
import com.setupsworks.marunthagam.modules.returns.service.SalesCreditNoteService.NoteOptions;
import com.setupsworks.marunthagam.modules.returns.service.SalesCreditNoteService.NotePage;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Credit notes given to customers (RET-02, /sales/credit-notes), read only. Thin: validates the request, calls the
 * service. The permission is checked in the service; the tenant comes from the token only.
 */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/sales-credit-notes", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Sales credit notes", description = "Credit notes given to customers. Status: DRAFT, POSTED, CANCELLED. "
        + "Settlement: refund, adjust against outstanding or use on future bills. Money is decimal text with 4 "
        + "decimals. Reading only: raising, settling and printing a credit note are not built yet.")
class SalesCreditNoteController {

    private final SalesCreditNoteService service;

    SalesCreditNoteController(SalesCreditNoteService service) {
        this.service = service;
    }

    @Operation(summary = "Sales credit notes (page envelope)",
            description = "Notes of every branch of the tenant, newest note date first, drafts included. Filters "
                    + "(all optional): q (note number, customer name or sales return number, 2+ characters), status "
                    + "(DRAFT, POSTED, CANCELLED, any case), partyId (a customer), branchId, settleMode (a code from "
                    + "/options), from / to (note date, yyyy-MM-dd, inclusive; from not after to). net is the note "
                    + "total after round-off. summary covers the whole filtered set: noteCount, netTotal (POSTED "
                    + "notes only) and draftCount. actions lists what can be done on the page; none is built yet so "
                    + "each says available false with a reason. Needs returns.creditnote.view.")
    @ApiResponse(responseCode = "200", description = "One page of credit notes")
    @ApiResponse(responseCode = "400", description = "RETURNS_CREDIT_NOTE_SEARCH_TOO_SHORT, "
            + "RETURNS_CREDIT_NOTE_STATUS_INVALID, RETURNS_CREDIT_NOTE_SETTLE_MODE_INVALID, "
            + "RETURNS_CREDIT_NOTE_DATE_RANGE_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "RETURNS_CREDIT_NOTE_BRANCH_NOT_FOUND, "
            + "RETURNS_CREDIT_NOTE_CUSTOMER_NOT_FOUND")
    @GetMapping
    NotePage list(@RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) @Size(max = 20) String status,
            @RequestParam(required = false) UUID partyId, @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @Size(max = 30) String settleMode,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") @Min(0) @Max(100_000) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(new Filters(q, status, partyId, branchId, settleMode, from, to), page, size);
    }

    @Operation(summary = "What the filters need",
            description = "The statuses and the settlements (code and label). Needs returns.creditnote.view.")
    @ApiResponse(responseCode = "200", description = "Options")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/options")
    NoteOptions options() {
        return service.options();
    }

    @Operation(summary = "One sales credit note",
            description = "ETag = the version. salesReturn and invoice are null when the note names none. Needs "
                    + "returns.creditnote.view.")
    @ApiResponse(responseCode = "200", description = "The credit note")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "RETURNS_CREDIT_NOTE_NOT_FOUND (also another tenant's note)")
    @GetMapping("/{id}")
    ResponseEntity<NoteDetail> get(@PathVariable UUID id) {
        NoteDetail n = service.get(id);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(n.version())).body(n);
    }
}
