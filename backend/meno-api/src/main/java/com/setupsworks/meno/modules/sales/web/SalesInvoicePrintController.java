package com.setupsworks.meno.modules.sales.web;

import java.util.UUID;

import com.setupsworks.meno.modules.sales.service.SalesInvoicePrintService;
import com.setupsworks.meno.modules.sales.service.SalesInvoicePrintService.PrintResult;
import com.setupsworks.meno.modules.sales.service.SalesInvoicePrintService.PrintView;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Bill reprint (POS-10 / POS-25 / POS-27). Thin: validates, calls the service. */
@RestController
@RequestMapping(path = "/api/v1/sales/invoices", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Sales invoices", description = "Sales invoice list, details and printing.")
class SalesInvoicePrintController {

    record PrintRequest(@NotBlank(message = "Choose a print layout.") @Size(max = 30) String template) {}

    private final SalesInvoicePrintService service;

    SalesInvoicePrintController(SalesInvoicePrintService service) {
        this.service = service;
    }

    @GetMapping("/{id}/print")
    @Operation(summary = "Everything the print page shows",
            description = "The posted invoice, the letterhead, the tenant's active print layouts, the verification token "
                    + "(null until the first print), how many copies were printed and the history (newest first, 20). "
                    + "Needs sales.invoice.print. A draft, another tenant's invoice or an unknown id is 404; a cancelled "
                    + "invoice is 422 SALES_PRINT_NOT_POSTED.")
    PrintView view(@PathVariable UUID id) {
        return service.view(id);
    }

    @PostMapping("/{id}/prints")
    @Operation(summary = "Record a print and get its copy number",
            description = "Copy 1 is the original, copy 2 onwards is a duplicate copy. Idempotency-Key makes a retry "
                    + "return the same copy (200, replayed true) instead of counting another reprint. 201 on a new print.")
    ResponseEntity<PrintResult> print(@PathVariable UUID id,
            @RequestHeader(name = "Idempotency-Key", required = false) UUID idempotencyKey,
            @Valid @RequestBody PrintRequest r) {
        PrintResult result = service.print(id, r.template(), idempotencyKey);
        return result.replayed() ? ResponseEntity.ok(result) : ResponseEntity.status(201).body(result);
    }
}
