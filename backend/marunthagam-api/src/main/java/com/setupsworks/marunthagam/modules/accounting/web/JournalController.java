package com.setupsworks.marunthagam.modules.accounting.web;

import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.accounting.dto.request.JournalRequest;
import com.setupsworks.marunthagam.modules.accounting.dto.request.NarrationTemplateRequest;
import com.setupsworks.marunthagam.modules.accounting.dto.request.ReverseJournalRequest;
import com.setupsworks.marunthagam.modules.accounting.dto.response.JournalOptionsResponse;
import com.setupsworks.marunthagam.modules.accounting.dto.response.JournalPageResponse;
import com.setupsworks.marunthagam.modules.accounting.dto.response.JournalResponse;
import com.setupsworks.marunthagam.modules.accounting.dto.response.NarrationTemplateResponse;
import com.setupsworks.marunthagam.modules.accounting.service.JournalService;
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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Journal, contra, receipt and payment vouchers and narration templates (ACX-01). */
@RestController
@RequestMapping(path = "/api/v1/accounting/journal", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Journal vouchers", description = "Manual journal, contra, receipt and payment vouchers with narration templates.")
@RequiresPermission("accounting.journal.view")
class JournalController {

    private final JournalService service;

    JournalController(JournalService service) {
        this.service = service;
    }

    @Operation(operationId = "getJournalOptions", summary = "Kinds, branches, ledgers and narration templates for the voucher form", description = "Needs accounting.journal.view. Ledgers are the chart's, without customers' and suppliers' own; `money` marks cash and bank ledgers.")
    @GetMapping("/options")
    JournalOptionsResponse options() {
        return service.options();
    }

    @Operation(operationId = "listJournalVouchers", summary = "Manual vouchers, newest first", description = "Needs accounting.journal.view. kind JOURNAL, CONTRA, RECEIPT, PAYMENT or ALL; status POSTED, REVERSED or ALL; q matches number, narration or reference (2+ letters); date range.")
    @GetMapping
    JournalPageResponse list(@RequestParam(required = false) String kind, @RequestParam(required = false) String status, @RequestParam(required = false) String q, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to, @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(kind, status, q, from, to, page, size);
    }

    @Operation(operationId = "postJournalVoucher", summary = "Post a journal, contra, receipt or payment voucher",
            description = "Needs accounting.journal.manage. The body carries a client-made id: repeating it with the same content returns the same voucher (200), with other content 409 ACCOUNTING_JOURNAL_ID_REUSED. Lines are Dr / Cr amounts with total Dr = total Cr. A journal touches no cash or bank ledger; a contra is one Dr and one Cr, "
                    + "both cash or bank; a receipt debits cash or bank; a payment credits cash or bank; no customer's or supplier's own ledger. The date is not in the future. A locked period refuses it (422 PERIOD_LOCKED).")
    @RequiresPermission("accounting.journal.manage")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<JournalResponse> post(@RequestBody JournalRequest in) {
        JournalService.Posted p = service.post(in);
        ResponseEntity.BodyBuilder res = p.replayed() ? ResponseEntity.ok() : ResponseEntity.status(HttpStatus.CREATED);
        return res.location(URI.create("/api/v1/accounting/journal/" + p.voucher().voucher().id())).header(HttpHeaders.ETAG, Versions.etag(p.voucher().voucher().version())).body(p.voucher());
    }

    @Operation(operationId = "getJournalVoucher", summary = "One manual voucher with its lines", description = "Needs accounting.journal.view. ETag = the version.")
    @GetMapping("/{id}")
    ResponseEntity<JournalResponse> get(@PathVariable UUID id) {
        JournalResponse d = service.get(id);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(d.voucher().version())).body(d);
    }

    @Operation(operationId = "reverseJournalVoucher", summary = "Reverse a manual voucher, with a reason", description = "Needs accounting.journal.manage. If-Match = the version. Posts the mirror voucher today; refused while the voucher's own date is in a locked period.")
    @RequiresPermission("accounting.journal.manage")
    @PostMapping(path = "/{id}/reverse", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<JournalResponse> reverse(@PathVariable UUID id, @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch, @RequestBody ReverseJournalRequest r) {
        JournalResponse d = service.reverse(id, r.reason(), Versions.fromIfMatch(ifMatch));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(d.voucher().version())).body(d);
    }

    @Operation(operationId = "listNarrationTemplates", summary = "Narration templates", description = "Needs accounting.journal.view.")
    @GetMapping("/templates")
    List<NarrationTemplateResponse> templates() {
        return service.templates();
    }

    @Operation(operationId = "addNarrationTemplate", summary = "Add a narration template", description = "Needs accounting.journal.manage. kind may be empty (every kind). 409 ACCOUNTING_TEMPLATE_NAME_TAKEN.")
    @RequiresPermission("accounting.journal.manage")
    @PostMapping(path = "/templates", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<NarrationTemplateResponse> addTemplate(@RequestBody NarrationTemplateRequest in) {
        NarrationTemplateResponse t = service.addTemplate(in);
        return ResponseEntity.status(HttpStatus.CREATED).header(HttpHeaders.ETAG, Versions.etag(t.version())).body(t);
    }

    @Operation(operationId = "updateNarrationTemplate", summary = "Change or switch off a narration template", description = "Needs accounting.journal.manage. If-Match = the version.")
    @RequiresPermission("accounting.journal.manage")
    @PutMapping(path = "/templates/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<NarrationTemplateResponse> updateTemplate(@PathVariable UUID id, @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch, @RequestBody NarrationTemplateRequest in) {
        NarrationTemplateResponse t = service.updateTemplate(id, in, Versions.fromIfMatch(ifMatch));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(t.version())).body(t);
    }
}
