package com.setupsworks.marunthagam.modules.sales.web;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.dto.request.SalesLabelPrintRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.SalesPrintRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesPrintResultResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesPrintViewResponse;
import com.setupsworks.marunthagam.modules.sales.service.SalesInvoicePrintService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Bill reprint (POS-10 / POS-25 / POS-27). Thin: validates, calls the service. */
@RestController
@RequestMapping(path = "/api/v1/sales/invoices", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("sales.invoice.print")
@Tag(name = "Sales invoices", description = "Sales invoice list, details and printing.")
class SalesInvoicePrintController {

    private final SalesInvoicePrintService service;

    SalesInvoicePrintController(SalesInvoicePrintService service) {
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
