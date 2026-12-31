package com.setupsworks.marunthagam.modules.reporting.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.reporting.service.StatementService;
import com.setupsworks.marunthagam.modules.reporting.service.StatementService.Channels;
import com.setupsworks.marunthagam.modules.reporting.service.StatementService.Kind;
import com.setupsworks.marunthagam.modules.reporting.service.StatementService.SendRequest;
import com.setupsworks.marunthagam.modules.reporting.service.StatementService.SendView;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Account statements (PTY-13): the PDF, what can be sent where, and sending. Tenant from the token; permissions in the service. */
@RestController
@RequestMapping(path = "/api/v1", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Account statements", description = "A customer's or supplier's ledger of a period as a PDF, sent by email or WhatsApp.")
class StatementController {

    private final StatementService service;

    StatementController(StatementService service) {
        this.service = service;
    }

    @Operation(operationId = "downloadCustomerStatement", summary = "A customer's account statement as a PDF",
            description = "Needs party.ledger.view. The same figures as the customer's ledger for from..to (both optional, at most "
                    + "meno.party.ledger.max-range-days apart); the opening balance carries everything before from.")
    @ApiResponse(responseCode = "200", description = "The PDF", content = @Content(mediaType = "application/pdf"))
    @ApiResponse(responseCode = "400", description = "PARTY_LEDGER_RANGE_INVALID, PARTY_LEDGER_RANGE_TOO_LONG, STATEMENT_TOO_LONG")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PARTY_CUSTOMER_NOT_FOUND")
    @GetMapping(path = "/customers/{id}/statement", produces = MediaType.APPLICATION_PDF_VALUE)
    ResponseEntity<byte[]> customerPdf(@PathVariable UUID id,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return pdf(service.pdf(Kind.CUSTOMER, id, from, to));
    }

    @Operation(operationId = "downloadSupplierStatement", summary = "A supplier's account statement as a PDF",
            description = "Needs party.ledger.view. The same figures as the supplier's ledger for from..to.")
    @ApiResponse(responseCode = "200", description = "The PDF", content = @Content(mediaType = "application/pdf"))
    @ApiResponse(responseCode = "400", description = "PARTY_LEDGER_RANGE_INVALID, PARTY_LEDGER_RANGE_TOO_LONG, STATEMENT_TOO_LONG")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PARTY_SUPPLIER_NOT_FOUND")
    @GetMapping(path = "/suppliers/{id}/statement", produces = MediaType.APPLICATION_PDF_VALUE)
    ResponseEntity<byte[]> supplierPdf(@PathVariable UUID id,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return pdf(service.pdf(Kind.SUPPLIER, id, from, to));
    }

    @Operation(operationId = "getCustomerStatementChannels", summary = "How a customer's statement can be sent, and the last sends",
            description = "Needs party.ledger.view. Channels are true only when the business has set them up and the viewer may send; "
                    + "history is empty without party.statement.send.")
    @ApiResponse(responseCode = "200", description = "Channels and history")
    @ApiResponse(responseCode = "404", description = "PARTY_CUSTOMER_NOT_FOUND")
    @GetMapping("/customers/{id}/statement/channels")
    Channels customerChannels(@PathVariable UUID id) {
        return service.channels(Kind.CUSTOMER, id);
    }

    @Operation(operationId = "getSupplierStatementChannels", summary = "How a supplier's statement can be sent, and the last sends")
    @ApiResponse(responseCode = "200", description = "Channels and history")
    @ApiResponse(responseCode = "404", description = "PARTY_SUPPLIER_NOT_FOUND")
    @GetMapping("/suppliers/{id}/statement/channels")
    Channels supplierChannels(@PathVariable UUID id) {
        return service.channels(Kind.SUPPLIER, id);
    }

    @Operation(operationId = "sendCustomerStatement", summary = "Send a customer's statement by email or WhatsApp",
            description = "Needs party.statement.send. EMAIL attaches the PDF to the customer's primary email; WHATSAPP sends the approved "
                    + "template with the period and closing balance to the customer's mobile, only if they opted in. Each attempt is recorded.")
    @ApiResponse(responseCode = "200", description = "The recorded send")
    @ApiResponse(responseCode = "400", description = "STATEMENT_CHANNEL_INVALID, range errors, STATEMENT_TOO_LONG")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PARTY_CUSTOMER_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "STATEMENT_NO_EMAIL, STATEMENT_NO_PHONE, STATEMENT_WHATSAPP_NO_CONSENT, STATEMENT_CHANNEL_UNAVAILABLE, STATEMENT_PARTY_MERGED")
    @ApiResponse(responseCode = "502", description = "STATEMENT_SEND_FAILED")
    @PostMapping(path = "/customers/{id}/statement/send", consumes = MediaType.APPLICATION_JSON_VALUE)
    SendView sendCustomer(@PathVariable UUID id, @RequestBody SendRequest request) {
        return service.send(Kind.CUSTOMER, id, request);
    }

    @Operation(operationId = "sendSupplierStatement", summary = "Send a supplier's statement by email or WhatsApp",
            description = "Needs party.statement.send. Same rules as for a customer.")
    @ApiResponse(responseCode = "200", description = "The recorded send")
    @ApiResponse(responseCode = "404", description = "PARTY_SUPPLIER_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "STATEMENT_NO_EMAIL, STATEMENT_NO_PHONE, STATEMENT_WHATSAPP_NO_CONSENT, STATEMENT_CHANNEL_UNAVAILABLE, STATEMENT_PARTY_MERGED")
    @PostMapping(path = "/suppliers/{id}/statement/send", consumes = MediaType.APPLICATION_JSON_VALUE)
    SendView sendSupplier(@PathVariable UUID id, @RequestBody SendRequest request) {
        return service.send(Kind.SUPPLIER, id, request);
    }

    private static ResponseEntity<byte[]> pdf(StatementService.File f) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(f.fileName()).build().toString())
                .body(f.pdf());
    }
}
