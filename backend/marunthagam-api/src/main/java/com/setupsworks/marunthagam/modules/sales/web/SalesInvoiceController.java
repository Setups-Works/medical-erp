package com.setupsworks.marunthagam.modules.sales.web;

import java.time.LocalDate;
import java.net.URI;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;

import com.setupsworks.marunthagam.modules.sales.service.SalesInvoiceService;
import com.setupsworks.marunthagam.modules.sales.service.SalesInvoiceService.InvoiceDetail;
import com.setupsworks.marunthagam.modules.sales.service.SalesInvoiceService.InvoicePage;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;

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

    record CreateLineRequest(@NotNull(message = "Choose a medicine.") UUID itemId,
            @NotNull(message = "Choose a batch.") UUID batchId,
            @NotBlank(message = "Enter quantity.") @Size(max = 13) String qty,
            @Size(max = 6) String discountPct,
            @Size(max = 6) String cashDiscountPct,
            @Size(max = 6) String specialDiscountPct,
            Boolean replacement) {}

    @io.swagger.v3.oas.annotations.media.Schema(name = "InvoiceChargeRequest")
    record ChargeRequest(@NotBlank(message = "Choose the kind of charge.") @Size(max = 20) String kind,
            @NotBlank(message = "Enter the charge.") @Size(max = 13) String amount) {}

    record CreateInvoiceRequest(UUID partyId, @NotNull(message = "Choose a branch.") UUID branchId,
            @NotNull(message = "Choose the pharmacist on duty.") UUID pharmacistId,
            @NotBlank(message = "Choose the sale type.") @Size(max = 10) String saleType,
            @Size(max = 50) String paymentMode,
            @NotBlank(message = "Choose a print template.") @Size(max = 30) String printTemplate,
            boolean compositionScheme,
            @Size(max = 12) String tcsPct,
            @Size(max = 12) String tcsAmount,
            @Size(max = 12) String tdsPct,
            @Size(max = 12) String tdsAmount,
            @NotEmpty(message = "Add at least one line.") @Size(max = 500) List<@Valid CreateLineRequest> lines,
            @Size(max = 10) List<@Valid ChargeRequest> charges) {}

    @GetMapping("/print-options")
    List<SalesInvoiceService.PrintTemplateOption> printOptions() {
        return service.printTemplates();
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<SalesInvoiceService.CreateResult> create(
            @RequestHeader(name = "Idempotency-Key", required = false) UUID idempotencyKey,
            @Valid @RequestBody CreateInvoiceRequest r) {
        var saved = service.create(new SalesInvoiceService.CreateInvoice(r.partyId(), r.branchId(), r.saleType(),
                r.paymentMode(), r.printTemplate(), r.compositionScheme(), r.tcsPct(), r.tcsAmount(),
                r.tdsPct(), r.tdsAmount(), r.pharmacistId(), r.lines().stream()
                        .map(l -> new SalesInvoiceService.CreateLine(l.itemId(), l.batchId(), l.qty(),
                                l.discountPct(), l.cashDiscountPct(), l.specialDiscountPct(), Boolean.TRUE.equals(l.replacement()))).toList(),
                r.charges() == null ? null : r.charges().stream().map(ch -> new SalesInvoiceService.ChargeInput(ch.kind(), ch.amount())).toList()),
                idempotencyKey);
        var builder = saved.replayed() ? ResponseEntity.ok()
                : ResponseEntity.created(URI.create("/api/v1/sales/invoices/" + saved.id()));
        return builder.header(HttpHeaders.ETAG, Versions.etag(saved.version())).body(saved);
    }

    @PostMapping("/{id}/post")
    ResponseEntity<InvoiceDetail> post(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        InvoiceDetail invoice = service.post(id, Versions.fromIfMatch(ifMatch));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(invoice.version())).body(invoice);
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
