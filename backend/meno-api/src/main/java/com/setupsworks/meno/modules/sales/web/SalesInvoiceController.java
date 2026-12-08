package com.setupsworks.meno.modules.sales.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.meno.common.web.Versions;

import com.setupsworks.meno.modules.sales.service.SalesInvoiceService;
import com.setupsworks.meno.modules.sales.service.SalesInvoiceService.InvoiceDetail;
import com.setupsworks.meno.modules.sales.service.SalesInvoiceService.InvoicePage;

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
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Sales invoices (POS-20, /sales/invoices), the list and one invoice. Thin: validates the request, calls the service. The
 * permission is checked in the service; the tenant comes from the token only.
 */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/sales/invoices", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Sales invoices", description = "Counter and wholesale invoices. Status: POSTED or CANCELLED (drafts are "
        + "never listed). Only the list and the details exist so far: billing, posting, credit notes and printing are not built, so "
        + "no invoice can be created yet. Money is decimal text with 4 decimals.")
class SalesInvoiceController {

    private final SalesInvoiceService service;

    SalesInvoiceController(SalesInvoiceService service) {
        this.service = service;
    }

    @Operation(summary = "Sales invoices (page envelope)",
            description = "Invoices of every branch of the tenant, newest invoice date first. Filters (all optional): "
                    + "q (document number, customer name or customer GSTIN, 2+ characters), status (POSTED, "
                    + "CANCELLED or ALL, any case; default ALL = posted and cancelled, drafts are never listed), "
                    + "partyId (a customer), branchId, from / to (invoice date, yyyy-MM-dd, inclusive; from not "
                    + "after to; at most meno.sales.invoice-max-range-days days apart when both are given). "
                    + "customerName is the name kept on the invoice (null for a walk-in with no name). tax = CGST + "
                    + "SGST + IGST + cess; net is the invoice total after round-off. summary covers the whole "
                    + "filtered set: invoiceCount, netTotal (cancelled invoices left out) and cancelledCount. "
                    + "actions lists what can be done with an invoice (REPRINT, SHARE, CANCEL); none is built yet "
                    + "so each says available false with a reason. Needs sales.invoice.view.")
    @ApiResponse(responseCode = "200", description = "One page of invoices")
    @ApiResponse(responseCode = "400", description = "SALES_SEARCH_TOO_SHORT, SALES_STATUS_INVALID, "
            + "SALES_DATE_RANGE_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "SALES_BRANCH_NOT_FOUND, SALES_CUSTOMER_NOT_FOUND")
    @GetMapping
    InvoicePage list(@RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) @Size(max = 20) String status,
            @RequestParam(required = false) UUID partyId, @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(new SalesInvoiceService.Filters(q, status, partyId, branchId, from, to), page, size);
    }

    @Operation(summary = "One sales invoice with its lines",
            description = "A posted or cancelled invoice of the tenant: header, customer (partyId null = walk-in), "
                    + "lines in entry order (a snapshot of what was sold), totals (tax = CGST + SGST + IGST + cess, "
                    + "net = total after round-off), posting and cancellation facts and actions (REPRINT, "
                    + "SHARE_WHATSAPP, SHARE_SMS, CANCEL; none is built yet so each says available false with a "
                    + "reason). Money and quantities are decimal text with 4 decimals. ETag = version. A draft, an "
                    + "unknown id and another tenant's id are all 404. Needs sales.invoice.view.")
    @ApiResponse(responseCode = "200", description = "The invoice")
    @ApiResponse(responseCode = "400", description = "The id is not a UUID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "SALES_INVOICE_NOT_FOUND")
    @GetMapping("/{id}")
    ResponseEntity<InvoiceDetail> get(@PathVariable UUID id) {
        InvoiceDetail invoice = service.get(id);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(invoice.version())).body(invoice);
    }
}
