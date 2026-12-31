package com.setupsworks.marunthagam.modules.returns.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.returns.dto.response.CreditNotePrintResultResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.CreditNotePrintViewResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.SalesCreditNoteDetailResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.SalesCreditNoteOptionsResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.SalesCreditNotePageResponse;
import com.setupsworks.marunthagam.modules.returns.service.CreditNotePrintService;
import com.setupsworks.marunthagam.modules.returns.service.SalesCreditNoteService;
import com.setupsworks.marunthagam.modules.returns.service.SalesCreditNoteService.Filters;
import com.setupsworks.marunthagam.security.RequiresPermission;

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
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Credit notes given to customers (RET-02, /sales/credit-notes): read and print. Thin: validates the request, calls the
 * service. The permission is checked here; the tenant comes from the token only.
 */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/sales-credit-notes", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("returns.creditnote.view")
@Tag(name = "Sales credit notes", description = "Credit notes given to customers. Status: DRAFT, POSTED, CANCELLED. "
        + "Settlement: refund, adjust against outstanding or use on future bills. Money is decimal text with 4 "
        + "decimals. A note is raised and settled by posting a sales return.")
class SalesCreditNoteController {

    private final SalesCreditNoteService service;
    private final CreditNotePrintService prints;

    SalesCreditNoteController(SalesCreditNoteService service, CreditNotePrintService prints) {
        this.service = service;
        this.prints = prints;
    }

    @Operation(summary = "Sales credit notes (page envelope)",
            description = "Notes of every branch of the tenant, newest note date first, drafts included. Filters "
                    + "(all optional): q (note number, customer name or sales return number, 2+ characters), status "
                    + "(DRAFT, POSTED, CANCELLED, any case), partyId (a customer), branchId, settleMode (a code from "
                    + "/options), from / to (note date, yyyy-MM-dd, inclusive; from not after to). net is the note "
                    + "total after round-off. summary covers the whole filtered set: noteCount, netTotal (POSTED "
                    + "notes only) and draftCount. actions says where each thing is done; PRINT is "
                    + "available when the caller may print. Needs returns.creditnote.view.")
    @ApiResponse(responseCode = "200", description = "One page of credit notes")
    @ApiResponse(responseCode = "400", description = "RETURNS_CREDIT_NOTE_SEARCH_TOO_SHORT, "
            + "RETURNS_CREDIT_NOTE_STATUS_INVALID, RETURNS_CREDIT_NOTE_SETTLE_MODE_INVALID, "
            + "RETURNS_CREDIT_NOTE_DATE_RANGE_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "RETURNS_CREDIT_NOTE_BRANCH_NOT_FOUND, "
            + "RETURNS_CREDIT_NOTE_CUSTOMER_NOT_FOUND")
    @GetMapping
    SalesCreditNotePageResponse list(@RequestParam(required = false) @Size(max = 100) String q,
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
    SalesCreditNoteOptionsResponse options() {
        return service.options();
    }

    @Operation(summary = "One sales credit note",
            description = "ETag = the version. salesReturn and invoice are null when the note names none. Needs "
                    + "returns.creditnote.view.")
    @ApiResponse(responseCode = "200", description = "The credit note")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "RETURNS_CREDIT_NOTE_NOT_FOUND (also another tenant's note)")
    @GetMapping("/{id}")
    ResponseEntity<SalesCreditNoteDetailResponse> get(@PathVariable UUID id) {
        SalesCreditNoteDetailResponse n = service.get(id);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(n.version())).body(n);
    }

    @Operation(summary = "Everything the credit note paper shows",
            description = "The posted note, supplier, recipient's address, lines (one per GST rate on a rate-difference "
                    + "note), how many copies were printed and the history (newest first, 20). Needs "
                    + "returns.creditnote.print.")
    @ApiResponse(responseCode = "200", description = "The print view")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "RETURNS_CREDIT_NOTE_NOT_FOUND (also another tenant's note)")
    @ApiResponse(responseCode = "422", description = "RETURNS_CREDIT_NOTE_NOT_POSTED")
    @RequiresPermission("returns.creditnote.print")
    @GetMapping("/{id}/print")
    CreditNotePrintViewResponse printView(@PathVariable UUID id) {
        return prints.view(id);
    }

    @Operation(summary = "Record a print of a credit note and get its copy number",
            description = "Copy 1 is the original, copy 2 onwards is a duplicate copy. Idempotency-Key makes a retry "
                    + "return the same copy (200, replayed true). 201 on a new print. Needs returns.creditnote.print.")
    @ApiResponse(responseCode = "201", description = "A new copy")
    @ApiResponse(responseCode = "200", description = "The copy this request already made")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "RETURNS_CREDIT_NOTE_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_IDEMPOTENCY_KEY_REUSED")
    @ApiResponse(responseCode = "422", description = "RETURNS_CREDIT_NOTE_NOT_POSTED")
    @RequiresPermission("returns.creditnote.print")
    @PostMapping("/{id}/prints")
    ResponseEntity<CreditNotePrintResultResponse> print(@PathVariable UUID id,
            @RequestHeader(name = "Idempotency-Key", required = false) UUID idempotencyKey) {
        CreditNotePrintResultResponse r = prints.print(id, idempotencyKey);
        return ResponseEntity.status(r.replayed() ? 200 : 201).body(r);
    }
}
