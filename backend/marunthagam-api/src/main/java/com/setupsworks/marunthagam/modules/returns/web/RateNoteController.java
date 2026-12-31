package com.setupsworks.marunthagam.modules.returns.web;

import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.returns.dto.request.RateNoteCancelRequest;
import com.setupsworks.marunthagam.modules.returns.dto.request.RateNoteRequest;
import com.setupsworks.marunthagam.modules.returns.dto.response.RateNoteCreatedResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.RateNoteDetailResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.RateNoteInvoiceResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.RateNoteOptionsResponse;
import com.setupsworks.marunthagam.modules.returns.dto.response.RateNotePageResponse;
import com.setupsworks.marunthagam.modules.returns.service.RateNoteService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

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

/** Financial (rate-difference) credit and debit notes (ACC-15). Thin; permissions are checked in the service; the tenant comes from the token only. */
@RestController
@RequestMapping(path = "/api/v1/rate-notes", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("returns.ratenote.view")
@Tag(name = "Rate-difference notes", description = "Credit notes to customers (side SALE) and debit notes to suppliers (side PURCHASE) for a price difference on a posted invoice; no stock moves; GST at the invoice's own rates.")
class RateNoteController {

    private final RateNoteService service;

    RateNoteController(RateNoteService service) {
        this.service = service;
    }

    @Operation(operationId = "getRateNoteOptions", summary = "Settlements and limits for the note form", description = "Needs returns.ratenote.view.")
    @GetMapping("/options")
    RateNoteOptionsResponse options() {
        return service.options();
    }

    @Operation(operationId = "listRateNotes", summary = "Rate-difference notes, newest first",
            description = "Needs returns.ratenote.view. side SALE, PURCHASE or ALL; status POSTED, CANCELLED or ALL; q matches note number, party or invoice number (2+ letters); date range on the note date.")
    @GetMapping
    RateNotePageResponse list(@RequestParam(required = false) String side, @RequestParam(required = false) String status, @RequestParam(required = false) String q,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(side, status, q, from, to, page, size);
    }

    @Operation(operationId = "searchRateNoteInvoices", summary = "Posted invoices to raise a note against, with their GST rates and what is left to adjust at each",
            description = "Needs returns.ratenote.manage. side SALE (sales invoices) or PURCHASE (purchase invoices); q matches the invoice number or the party (2+ letters); the newest 20, at branches the person works at.")
    @RequiresPermission("returns.ratenote.manage")
    @GetMapping("/invoices")
    List<RateNoteInvoiceResponse> invoices(@RequestParam String side, @RequestParam(required = false) String q) {
        return service.invoices(side, q);
    }

    @Operation(operationId = "getRateNoteInvoice", summary = "One invoice with its GST rates and what is left to adjust", description = "Needs returns.ratenote.manage.")
    @RequiresPermission("returns.ratenote.manage")
    @GetMapping("/invoices/{side}/{id}")
    RateNoteInvoiceResponse invoice(@PathVariable String side, @PathVariable UUID id) {
        return service.invoice(side, id);
    }

    @Operation(operationId = "createRateNote", summary = "Raise a rate-difference note against a posted invoice",
            description = "Needs returns.ratenote.manage. Lines: one per GST rate of the invoice with the price difference (taxable value, above 0, up to 2 decimals, not above what is left at that rate). GST is worked out at that rate and split like the invoice. "
                    + "A reason is required; a credit note needs a settlement. Takes the next RCN (credit) or RDN (debit) number of the invoice's branch. Idempotency-Key: repeating with the same key returns the same note (200).")
    @RequiresPermission("returns.ratenote.manage")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<RateNoteDetailResponse> create(@RequestHeader(value = "Idempotency-Key", required = false) UUID key, @RequestBody RateNoteRequest in) {
        RateNoteCreatedResponse c = service.create(in, key);
        ResponseEntity.BodyBuilder res = c.replayed() ? ResponseEntity.ok() : ResponseEntity.status(HttpStatus.CREATED);
        return res.location(URI.create("/api/v1/rate-notes/" + in.side() + "/" + c.detail().note().id())).header(HttpHeaders.ETAG, Versions.etag(c.detail().note().version())).body(c.detail());
    }

    @Operation(operationId = "getRateNote", summary = "One note with its GST lines", description = "Needs returns.ratenote.view. ETag = the version.")
    @GetMapping("/{side}/{id}")
    ResponseEntity<RateNoteDetailResponse> get(@PathVariable String side, @PathVariable UUID id) {
        RateNoteDetailResponse d = service.get(side, id);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(d.note().version())).body(d);
    }

    @Operation(operationId = "cancelRateNote", summary = "Cancel a posted note, with a reason", description = "Needs returns.ratenote.manage. If-Match = the version. Posts the mirror voucher; the invoice's room is given back.")
    @RequiresPermission("returns.ratenote.manage")
    @PostMapping(path = "/{side}/{id}/cancel", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<RateNoteDetailResponse> cancel(@PathVariable String side, @PathVariable UUID id, @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch, @RequestBody RateNoteCancelRequest r) {
        RateNoteDetailResponse d = service.cancel(side, id, r.reason(), Versions.fromIfMatch(ifMatch));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(d.note().version())).body(d);
    }
}
