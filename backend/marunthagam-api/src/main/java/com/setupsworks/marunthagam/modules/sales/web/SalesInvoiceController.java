package com.setupsworks.marunthagam.modules.sales.web;

import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.sales.dto.request.SalesInvoiceCreateRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.SalesInvoiceFilter;
import com.setupsworks.marunthagam.modules.sales.dto.request.SalesInvoiceQuoteRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesInvoiceCreatedResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesInvoiceDetailResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesInvoicePageResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesPrintTemplateResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesInvoiceDraftResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.SalesInvoiceQuoteResponse;
import com.setupsworks.marunthagam.modules.sales.service.SalesInvoiceDraftService;
import com.setupsworks.marunthagam.modules.sales.service.SalesInvoiceService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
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
@RequiresPermission("sales.invoice.view")
@Tag(name = "Sales invoices", description = "Counter and wholesale invoices. Status: POSTED, CANCELLED or DRAFT (listed only "
        + "when asked for). Money is decimal text with 4 decimals.")
class SalesInvoiceController {

    private final SalesInvoiceService service;

    private final SalesInvoiceDraftService drafts;

    SalesInvoiceController(SalesInvoiceService service, SalesInvoiceDraftService drafts) {
        this.drafts = drafts;
        this.service = service;
    }

    @GetMapping("/print-options")
    List<SalesPrintTemplateResponse> printOptions() {
        return service.printTemplates();
    }

    @RequiresPermission("sales.invoice.create")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<SalesInvoiceCreatedResponse> create(
            @RequestHeader(name = "Idempotency-Key", required = false) UUID idempotencyKey,
            @Valid @RequestBody SalesInvoiceCreateRequest r) {
        var saved = service.create(r, idempotencyKey);
        var builder = saved.replayed() ? ResponseEntity.ok()
                : ResponseEntity.created(URI.create("/api/v1/sales/invoices/" + saved.id()));
        return builder.header(HttpHeaders.ETAG, Versions.etag(saved.version())).body(saved);
    }

    @Operation(summary = "What an invoice being typed comes to",
            description = "The same sums as posting: the rate of each line (price list, margin rule, PTR), GST, charges and round-off, and what the "
                    + "retailer's record decides (due date, salesman, route, price list, licences). Saves nothing. A quantity may be 0 and stock is not checked. "
                    + "Needs sales.invoice.create.")
    @RequiresPermission("sales.invoice.create")
    @PostMapping(path = "/quote", consumes = MediaType.APPLICATION_JSON_VALUE)
    SalesInvoiceQuoteResponse quote(@Valid @RequestBody SalesInvoiceQuoteRequest r) {
        return drafts.quote(r);
    }

    @Operation(summary = "A saved draft, as the invoice form opens it", description = "Saving it again sends its id as replacesDraftId. Needs sales.invoice.create.")
    @ApiResponse(responseCode = "200", description = "The draft")
    @ApiResponse(responseCode = "404", description = "SALES_DRAFT_NOT_FOUND")
    @RequiresPermission("sales.invoice.create")
    @GetMapping("/drafts/{id}")
    SalesInvoiceDraftResponse draft(@PathVariable UUID id) {
        return drafts.open(id);
    }

    @Operation(summary = "Throw a draft away", description = "A draft has no number and holds no stock, so it is removed for good. Needs sales.invoice.create.")
    @ApiResponse(responseCode = "204", description = "Removed")
    @ApiResponse(responseCode = "409", description = "SALES_DRAFT_GONE, SALES_DRAFT_NUMBERED")
    @RequiresPermission("sales.invoice.create")
    @DeleteMapping("/drafts/{id}")
    ResponseEntity<Void> discard(@PathVariable UUID id) {
        service.discard(id);
        return ResponseEntity.noContent().build();
    }

    @RequiresPermission("sales.invoice.post")
    @PostMapping("/{id}/post")
    ResponseEntity<SalesInvoiceDetailResponse> post(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        SalesInvoiceDetailResponse invoice = service.post(id, Versions.fromIfMatch(ifMatch));
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(invoice.version())).body(invoice);
    }

    @Operation(summary = "Sales invoices (page envelope)",
            description = "Invoices of every branch of the tenant, newest invoice date first. Filters (all optional): "
                    + "q (document number, customer name or customer GSTIN, 2+ characters), status (POSTED, "
                    + "CANCELLED, DRAFT or ALL, any case; default ALL = posted and cancelled; DRAFT lists only drafts, whose docNo is null), "
                    + "onCredit (true = only those left on a customer's account), "
                    + "saleType (RETAIL or WHOLESALE; default both), partyId (a customer), branchId, from / to (invoice date, yyyy-MM-dd, inclusive; from not "
                    + "after to; at most meno.sales.invoice-max-range-days days apart when both are given). "
                    + "customerName is the name kept on the invoice (null for a walk-in with no name). tax = CGST + "
                    + "SGST + IGST + cess; net is the invoice total after round-off. summary covers the whole "
                    + "filtered set: invoiceCount, netTotal (cancelled invoices left out) and cancelledCount. "
                    + "actions lists what can be done with an invoice (REPRINT, SHARE, CANCEL), with a reason when it "
                    + "can't be done from the list. Needs sales.invoice.view.")
    @ApiResponse(responseCode = "200", description = "One page of invoices")
    @ApiResponse(responseCode = "400", description = "SALES_SEARCH_TOO_SHORT, SALES_STATUS_INVALID, SALES_TYPE_INVALID, "
            + "SALES_DATE_RANGE_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "SALES_BRANCH_NOT_FOUND, SALES_CUSTOMER_NOT_FOUND")
    @GetMapping
    SalesInvoicePageResponse list(@RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) @Size(max = 20) String status,
            @RequestParam(required = false) @Size(max = 10) String saleType,
            @RequestParam(required = false) UUID partyId, @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "false") boolean onCredit,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(new SalesInvoiceFilter(q, status, saleType, partyId, branchId, from, to, onCredit), page, size);
    }

    @Operation(summary = "One sales invoice with its lines",
            description = "A posted or cancelled invoice of the tenant: header, customer (partyId null = walk-in), "
                    + "lines in entry order (a snapshot of what was sold), totals (tax = CGST + SGST + IGST + cess, "
                    + "net = total after round-off), posting and cancellation facts and actions (REPRINT, "
                    + "SHARE_WHATSAPP, SHARE_SMS, CANCEL, each with a reason when it can't be done). Money and quantities are decimal text with 4 decimals. ETag = version. A draft, an "
                    + "unknown id and another tenant's id are all 404. Needs sales.invoice.view.")
    @ApiResponse(responseCode = "200", description = "The invoice")
    @ApiResponse(responseCode = "400", description = "The id is not a UUID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "SALES_INVOICE_NOT_FOUND")
    @GetMapping("/{id}")
    ResponseEntity<SalesInvoiceDetailResponse> get(@PathVariable UUID id) {
        SalesInvoiceDetailResponse invoice = service.get(id);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(invoice.version())).body(invoice);
    }
}
