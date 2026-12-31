package com.setupsworks.marunthagam.modules.returns.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.returns.dto.response.DebitNoteDetailResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.DebitNoteOptionsResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.DebitNotePageResponse;
import com.setupsworks.marunthagam.modules.returns.service.DebitNoteService;
import com.setupsworks.marunthagam.modules.returns.service.DebitNoteService.Filters;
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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Debit notes raised on suppliers (RET-03), read only: /purchase/debit-notes. Thin: validates the request and calls
 * the service, which checks the permission; the tenant comes from the token only.
 */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/purchase-debit-notes", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("returns.debitnote.view")
@Tag(name = "Purchase debit notes", description = "Debit notes raised on suppliers. Status: DRAFT, POSTED, "
        + "CANCELLED. Money is decimal text with 4 decimals. Reading only: raising a debit note is not built yet.")
class DebitNoteController {

    private final DebitNoteService service;

    DebitNoteController(DebitNoteService service) {
        this.service = service;
    }

    @Operation(summary = "Supplier debit notes (page envelope)",
            description = "Every branch of the tenant, newest first. Filters (all optional): status, supplierId, q "
                    + "(debit note number or supplier name, 2+ characters), from / to (note date, inclusive). Needs "
                    + "returns.debitnote.view.")
    @ApiResponse(responseCode = "200", description = "One page of debit notes")
    @ApiResponse(responseCode = "400", description = "RETURNS_SEARCH_TOO_SHORT, RETURNS_STATUS_INVALID, "
            + "RETURNS_DATE_RANGE_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    DebitNotePageResponse list(@RequestParam(required = false) @Size(max = 20) String status,
            @RequestParam(required = false) UUID supplierId,
            @RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") @Min(0) @Max(100_000) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(200) int size) {
        return service.list(new Filters(status, supplierId, q, from, to), page, size);
    }

    @Operation(summary = "What the debit note list needs",
            description = "The statuses, for the filter. Needs returns.debitnote.view.")
    @ApiResponse(responseCode = "200", description = "Options")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/options")
    DebitNoteOptionsResponse options() {
        return service.options();
    }

    @Operation(summary = "One supplier debit note", description = "ETag = the version. Needs returns.debitnote.view.")
    @ApiResponse(responseCode = "200", description = "The debit note")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "RETURNS_DEBIT_NOTE_NOT_FOUND (also another tenant's)")
    @GetMapping("/{id}")
    ResponseEntity<DebitNoteDetailResponse> get(@PathVariable UUID id) {
        DebitNoteDetailResponse note = service.get(id);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(note.version())).body(note);
    }
}
