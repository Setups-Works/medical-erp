package com.setupsworks.marunthagam.modules.sales.web;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.dto.request.SalesLabelPrintRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.SalesPrintRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesPrintResultResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesPrintViewResponse;
import com.setupsworks.marunthagam.modules.sales.service.SalesBillDocumentsService;
import com.setupsworks.marunthagam.modules.sales.service.SalesInvoicePrintService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Bill reprint (POS-10 / POS-25 / POS-27). Thin: validates, calls the service. */
@RestController
@RequestMapping(path = "/api/v1/sales/invoices", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("sales.invoice.print")
@Tag(name = "Sales invoices", description = "Sales invoice list, details and printing.")
class SalesInvoicePrintController {

    private final SalesInvoicePrintService service;
    private final SalesBillDocumentsService documents;

    SalesInvoicePrintController(SalesInvoicePrintService service, SalesBillDocumentsService documents) {
        this.documents = documents;
        this.service = service;
    }

    @PostMapping("/{id}/label-prints")
    @Operation(summary = "Record that dosage labels were printed from a bill",
            description = "Audit only: which bill and lines. The patient name and dose printed are never sent or stored. "
                    + "Needs sales.invoice.print. A draft, another tenant's invoice or an unknown id is 404.")
    @ApiResponse(responseCode = "204", description = "Recorded")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void recordLabelPrint(@PathVariable UUID id, @Valid @RequestBody SalesLabelPrintRequest r) {
        service.labelsPrinted(id, r);
    }

    @GetMapping("/{id}/print")
    @Operation(summary = "Everything the print page shows",
            description = "The posted invoice, the letterhead, the tenant's active print layouts, the verification token "
                    + "(null until the first print), how many copies were printed and the history (newest first, 20). "
                    + "Needs sales.invoice.print. A draft, another tenant's invoice or an unknown id is 404; a cancelled "
                    + "invoice is 422 SALES_PRINT_NOT_POSTED.")
    SalesPrintViewResponse view(@PathVariable UUID id) {
        return service.view(id);
    }

    @GetMapping(path = "/{id}/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    @Operation(operationId = "downloadSalesInvoicePdf", summary = "The bill as a PDF, to share or print",
            description = "The same PDF that goes with a WhatsApp message. copyNo: a copy recorded with POST prints; copy 2 onwards "
                    + "is marked as a duplicate on the paper. Without it, the customer's copy. Reading it records nothing. Needs sales.invoice.print.")
    @ApiResponse(responseCode = "200", description = "The PDF", content = @Content(mediaType = "application/pdf"))
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "SALES_INVOICE_NOT_FOUND (also another business's invoice), SALES_PRINT_COPY_NOT_FOUND")
    @ApiResponse(responseCode = "422", description = "SALES_PRINT_NOT_POSTED")
    ResponseEntity<byte[]> pdf(@PathVariable UUID id, @RequestParam(required = false) Integer copyNo) {
        var file = documents.download(id, copyNo);
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF).cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(file.fileName()).build().toString())
                .body(file.content());
    }

    @PostMapping("/{id}/prints")
    @Operation(summary = "Record a print and get its copy number",
            description = "Copy 1 is the original, copy 2 onwards is a duplicate copy. Idempotency-Key makes a retry "
                    + "return the same copy (200, replayed true) instead of counting another reprint. 201 on a new print.")
    ResponseEntity<SalesPrintResultResponse> print(@PathVariable UUID id,
            @RequestHeader(name = "Idempotency-Key", required = false) UUID idempotencyKey,
            @Valid @RequestBody SalesPrintRequest r) {
        SalesPrintResultResponse result = service.print(id, r, idempotencyKey);
        return result.replayed() ? ResponseEntity.ok(result) : ResponseEntity.status(201).body(result);
    }
}
