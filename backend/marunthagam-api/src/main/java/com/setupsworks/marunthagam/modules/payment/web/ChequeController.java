package com.setupsworks.marunthagam.modules.payment.web;

import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.payment.service.ChequeService;
import com.setupsworks.marunthagam.modules.payment.service.ChequeService.BookDetail;
import com.setupsworks.marunthagam.modules.payment.service.ChequeService.BookInput;
import com.setupsworks.marunthagam.modules.payment.service.ChequeService.BookView;
import com.setupsworks.marunthagam.modules.payment.service.ChequeService.FormatInput;
import com.setupsworks.marunthagam.modules.payment.service.ChequeService.FormatView;
import com.setupsworks.marunthagam.modules.payment.service.ChequeService.IssueInput;
import com.setupsworks.marunthagam.modules.payment.service.ChequeService.Issued;
import com.setupsworks.marunthagam.modules.payment.service.ChequeService.LeafView;
import com.setupsworks.marunthagam.modules.payment.service.ChequeService.Options;
import com.setupsworks.marunthagam.modules.payment.service.ChequeService.PrintView;
import com.setupsworks.marunthagam.modules.payment.service.ChequeService.Register;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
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

/** Cheque management (ACC-16): formats, books, leaves and the register. Permissions are checked in the service; the tenant comes from the token only. */
@RestController
@RequestMapping(path = "/api/v1", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Cheque management", description = "Cheque books per bank account, their numbered leaves, print layouts and the issued-cheque register.")
class ChequeController {

    @Schema(name = "ChequeReasonRequest")
    record ReasonRequest(String reason) {
    }

    private final ChequeService service;

    ChequeController(ChequeService service) {
        this.service = service;
    }

    private static <T> ResponseEntity<T> etag(T body, long version) {
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(version)).body(body);
    }

    @Operation(operationId = "getChequeOptions", summary = "Limits and choices for cheque forms", description = "Needs payment.cheque.view.")
    @GetMapping("/cheque-options")
    Options options() {
        return service.options();
    }

    @Operation(operationId = "listChequeFormats", summary = "The business's cheque print layouts",
            description = "Needs payment.cheque.view. A person with payment.cheque.manage gets the platform's starting layouts as their own on the first call.")
    @GetMapping("/cheque-formats")
    List<FormatView> formats() {
        return service.formats();
    }

    @Operation(operationId = "addChequeFormat", summary = "Add a cheque print layout (measures in mm)", description = "Needs payment.cheque.manage. 400 CHEQUE_FORMAT_NAME_INVALID, CHEQUE_FORMAT_SIZE_INVALID, CHEQUE_FORMAT_DATE_INVALID; 409 CHEQUE_FORMAT_NAME_TAKEN.")
    @PostMapping(path = "/cheque-formats", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<FormatView> addFormat(@RequestBody FormatInput in) {
        FormatView f = service.addFormat(in);
        return ResponseEntity.status(HttpStatus.CREATED).location(URI.create("/api/v1/cheque-formats/" + f.id())).header(HttpHeaders.ETAG, Versions.etag(f.version())).body(f);
    }

    @Operation(operationId = "updateChequeFormat", summary = "Change a layout or switch it off", description = "Needs payment.cheque.manage. If-Match = the version.")
    @PutMapping(path = "/cheque-formats/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<FormatView> updateFormat(@PathVariable UUID id, @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch, @RequestBody FormatInput in) {
        FormatView f = service.updateFormat(id, in, ifMatch);
        return etag(f, f.version());
    }

    @Operation(operationId = "listChequeBooks", summary = "Cheque books with the leaves left in each", description = "Needs payment.cheque.view. status ACTIVE, CLOSED or ALL (default).")
    @GetMapping("/cheque-books")
    List<BookView> books(@RequestParam(required = false) String status) {
        return service.books(status);
    }

    @Operation(operationId = "addChequeBook", summary = "Add a cheque book (a run of leaf numbers) for a bank account",
            description = "Needs payment.cheque.manage. 1 to meno.payment.cheque.max-leaves (200) leaves; the numbers may not overlap another book of the same account. 400 CHEQUE_BOOK_BANK_REQUIRED / BANK_INVALID / FORMAT_INVALID / RANGE_INVALID; 409 CHEQUE_BOOK_RANGE_TAKEN.")
    @PostMapping(path = "/cheque-books", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<BookDetail> addBook(@RequestBody BookInput in) {
        BookDetail d = service.addBook(in);
        return ResponseEntity.status(HttpStatus.CREATED).location(URI.create("/api/v1/cheque-books/" + d.book().id())).header(HttpHeaders.ETAG, Versions.etag(d.book().version())).body(d);
    }

    @Operation(operationId = "getChequeBook", summary = "One cheque book with every leaf, its print layout", description = "Needs payment.cheque.view. ETag = the version.")
    @GetMapping("/cheque-books/{id}")
    ResponseEntity<BookDetail> book(@PathVariable UUID id) {
        BookDetail d = service.book(id);
        return etag(d, d.book().version());
    }

    @Operation(operationId = "closeChequeBook", summary = "Close a cheque book", description = "Needs payment.cheque.manage. If-Match = the version. A closed book issues no more leaves; nothing is deleted.")
    @PostMapping("/cheque-books/{id}/close")
    ResponseEntity<BookDetail> close(@PathVariable UUID id, @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        BookDetail d = service.closeBook(id, ifMatch);
        return etag(d, d.book().version());
    }

    @Operation(operationId = "issueCheque", summary = "Write a cheque on the next unused leaf (or the named one)",
            description = "Needs payment.cheque.manage. Idempotency-Key: repeating with the same key returns the same cheque (200). Payee up to 100 characters; amount above 0, 2 decimals; date today up to 365 days ahead; an optional supplier payment it settles "
                    + "(one cheque per payment). 409 CHEQUE_BOOK_FULL / CHEQUE_BOOK_CLOSED / CHEQUE_PAYMENT_LINKED; 422 CHEQUE_LEAF_UNAVAILABLE.")
    @PostMapping(path = "/cheque-books/{id}/issue", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<LeafView> issue(@PathVariable UUID id, @RequestHeader(value = "Idempotency-Key", required = false) UUID key, @RequestBody IssueInput in) {
        Issued i = service.issue(id, in, key);
        ResponseEntity.BodyBuilder res = i.replayed() ? ResponseEntity.ok() : ResponseEntity.status(HttpStatus.CREATED);
        return res.header(HttpHeaders.ETAG, Versions.etag(i.leaf().version())).body(i.leaf());
    }

    @Operation(operationId = "clearCheque", summary = "Mark an issued cheque cleared", description = "Needs payment.cheque.manage. If-Match = the version. 409 CHEQUE_LEAF_STATE.")
    @PostMapping("/cheque-leaves/{id}/clear")
    ResponseEntity<LeafView> clear(@PathVariable UUID id, @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        LeafView l = service.clear(id, ifMatch);
        return etag(l, l.version());
    }

    @Operation(operationId = "cancelCheque", summary = "Cancel an issued cheque, with a reason", description = "Needs payment.cheque.manage. If-Match = the version. The leaf keeps its number; it is never reused.")
    @PostMapping(path = "/cheque-leaves/{id}/cancel", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<LeafView> cancel(@PathVariable UUID id, @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch, @RequestBody ReasonRequest r) {
        LeafView l = service.cancel(id, r.reason(), ifMatch);
        return etag(l, l.version());
    }

    @Operation(operationId = "voidChequeLeaf", summary = "Void an unused leaf (spoiled or lost), with a reason", description = "Needs payment.cheque.manage. If-Match = the version.")
    @PostMapping(path = "/cheque-leaves/{id}/void", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<LeafView> voidLeaf(@PathVariable UUID id, @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch, @RequestBody ReasonRequest r) {
        LeafView l = service.voidLeaf(id, r.reason(), ifMatch);
        return etag(l, l.version());
    }

    @Operation(operationId = "getChequePrint", summary = "What a cheque leaf needs to be printed: the cheque, the layout and the account holder", description = "Needs payment.cheque.view. Only an issued or cleared cheque.")
    @GetMapping("/cheque-leaves/{id}/print")
    PrintView print(@PathVariable UUID id) {
        return service.print(id);
    }

    @Operation(operationId = "chequeRegister", summary = "The issued-cheque register",
            description = "Needs payment.cheque.view. Every leaf that is not unused (issued, cleared, cancelled, void), newest cheque date first; status ISSUED, CLEARED, CANCELLED, VOID or ALL; bookId; q matches payee, number or note (2+ letters); date range on the cheque date. "
                    + "The counts and the outstanding amount (issued, not yet cleared) cover every cheque, not just the page.")
    @GetMapping("/cheques")
    Register register(@RequestParam(required = false) String status, @RequestParam(required = false) UUID bookId, @RequestParam(required = false) String q,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.register(status, bookId, q, from, to, page, size);
    }
}
