package com.setupsworks.marunthagam.modules.sales.web;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.service.PosBillService;
import com.setupsworks.marunthagam.modules.sales.service.QuotationService;
import com.setupsworks.marunthagam.modules.sales.service.QuotationService.Converted;
import com.setupsworks.marunthagam.modules.sales.service.QuotationService.Detail;
import com.setupsworks.marunthagam.modules.sales.service.QuotationService.NewLine;
import com.setupsworks.marunthagam.modules.sales.service.QuotationService.NewQuotation;
import com.setupsworks.marunthagam.modules.sales.service.QuotationService.Options;
import com.setupsworks.marunthagam.modules.sales.service.QuotationService.Page;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import org.springframework.format.annotation.DateTimeFormat;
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

/** Quotations (/sales/quotations, POS-19). Permissions are checked in the service. */
@RestController
@RequestMapping(path = "/api/v1/sales/quotations", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Quotations", description = "Priced offers convertible to a POS bill.")
class QuotationController {

    @Schema(name = "QuotationLineRequest")
    record LineRequest(UUID itemId, @Size(max = 20) String qty, @Size(max = 20) String looseQty, @Size(max = 10) String discountPct) {
    }

    @Schema(name = "QuotationCreateRequest")
    record CreateRequest(UUID branchId, UUID partyId, @Size(max = 200) String customerName, @Size(max = 300) String notes, @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate validUntil,
            @Size(max = 10) String billDiscountPct, List<LineRequest> lines) {
    }

    @Schema(name = "QuotationCancelRequest")
    record CancelRequest(@Size(max = 200) String reason) {
    }

    @Schema(name = "QuotationPaymentRequest")
    record PaymentRequest(@Size(max = 20) String tender, @Size(max = 20) String amount, @Size(max = 100) String reference, UUID terminalId) {
    }

    @Schema(name = "QuotationConvertRequest")
    record ConvertRequest(List<PaymentRequest> payments,
            @Schema(description = "Keys of the safety warnings confirmed for this bill (CMP-13)") List<String> safetyConfirmed) {
    }

    private final QuotationService service;

    QuotationController(QuotationService service) {
        this.service = service;
    }

    @Operation(operationId = "quotationOptions", summary = "Branches, statuses and limits for the quotations screen")
    @GetMapping("/options")
    Options options() {
        return service.options();
    }

    @Operation(operationId = "listQuotations", summary = "Quotations, newest first",
            description = "Needs sales.quotation.view; limited to the branches the person works at. status OPEN (valid, not yet billed) | EXPIRED (open past its date) | CONVERTED | CANCELLED | ALL (default); "
                    + "q searches the number and the customer name (2+ characters).")
    @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = Page.class)))
    @ApiResponse(responseCode = "400", description = "SALES_QUOTATION_STATUS_INVALID, SALES_QUOTATION_SEARCH_TOO_SHORT")
    @ApiResponse(responseCode = "404", description = "SALES_QUOTATION_BRANCH_NOT_FOUND")
    @GetMapping
    Page list(@RequestParam(required = false) String status, @RequestParam(required = false) UUID branchId, @RequestParam(required = false) String q, @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(status, branchId, q, page, size);
    }

    @Operation(operationId = "getQuotation", summary = "One quotation with its priced lines")
    @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = Detail.class)))
    @ApiResponse(responseCode = "404", description = "SALES_QUOTATION_NOT_FOUND (also another business's)")
    @GetMapping("/{id}")
    ResponseEntity<Detail> get(@PathVariable UUID id) {
        Detail d = service.get(id);
        return ResponseEntity.ok().eTag("\"" + d.version() + "\"").body(d);
    }

    @Operation(operationId = "createQuotation", summary = "Make a quotation",
            description = "Needs sales.quotation.manage (and sales.bill.create, because the lines are priced by the counter engine). Idempotency-Key makes a retry return the first quotation. Each line: medicine, "
                    + "quantity in packs and/or loose, optional discount percent; the price, GST and totals are a snapshot of what the counter would bill now. validUntil defaults to the configured days ahead. "
                    + "Reserves no stock. A quotation is never edited: cancel it and make another.")
    @ApiResponse(responseCode = "201", description = "Created", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = Detail.class)))
    @ApiResponse(responseCode = "400", description = "SALES_QUOTATION_LINES_REQUIRED, SALES_QUOTATION_VALIDITY_INVALID, SALES_QUOTATION_BRANCH_INVALID, SALES_QUOTATION_NOTES_INVALID, plus the counter's line errors (SALES_POS_*)")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "SALES_QUOTATION_PARTY_NOT_FOUND")
    @ApiResponse(responseCode = "422", description = "SALES_QUOTATION_PARTY_INACTIVE, SALES_QUOTATION_TOO_MANY_LINES, SALES_QUOTATION_NO_FINANCIAL_YEAR")
    @PostMapping
    ResponseEntity<Detail> create(@RequestBody CreateRequest body, @RequestHeader(name = "Idempotency-Key", required = false) UUID key) {
        List<NewLine> lines = body.lines() == null ? null : body.lines().stream().map(l -> new NewLine(l.itemId(), l.qty(), l.looseQty(), l.discountPct())).toList();
        Detail d = service.create(new NewQuotation(body.branchId(), body.partyId(), body.customerName(), body.notes(), body.validUntil(), body.billDiscountPct(), lines), key);
        return ResponseEntity.status(HttpStatus.CREATED).eTag("\"" + d.version() + "\"").body(d);
    }

    @Operation(operationId = "cancelQuotation", summary = "Cancel an open quotation", description = "Needs sales.quotation.manage; If-Match carries the version; a reason of 3 to 200 characters.")
    @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = Detail.class)))
    @ApiResponse(responseCode = "409", description = "SALES_QUOTATION_NOT_OPEN, COMMON_VERSION_CONFLICT")
    @PostMapping("/{id}/cancel")
    Detail cancel(@PathVariable UUID id, @RequestBody CancelRequest body, @RequestHeader(name = "If-Match", required = false) String ifMatch) {
        return service.cancel(id, body.reason(), ifMatch);
    }

    @Operation(operationId = "convertQuotation", summary = "Convert an open quotation into a POS bill",
            description = "Needs sales.quotation.manage and sales.bill.create; If-Match carries the version and Idempotency-Key is required (it is the bill's key, so a retry never bills twice). Posts a real bill with the "
                    + "same medicines, quantities, discounts and customer at TODAY's price, tax and stock (priceChanged says the total differs from the quotation) and the payments given, "
                    + "then closes the quotation with the bill's number. An expired quotation is refused (422 SALES_QUOTATION_EXPIRED). Everything the counter refuses (no stock, credit limit, prescription) is refused here too, and nothing changes.")
    @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = Converted.class)))
    @ApiResponse(responseCode = "409", description = "SALES_QUOTATION_NOT_OPEN, COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "422", description = "SALES_QUOTATION_EXPIRED, and the counter's own refusals (SALES_POS_*)")
    @PostMapping("/{id}/convert")
    Converted convert(@PathVariable UUID id, @RequestBody ConvertRequest body, @RequestHeader(name = "If-Match", required = false) String ifMatch,
            @RequestHeader(name = "Idempotency-Key", required = false) UUID key) {
        List<PosBillService.NewPayment> payments = body.payments() == null ? List.of() : body.payments().stream().map(p -> new PosBillService.NewPayment(p.tender(), p.amount(), p.reference(), p.terminalId())).toList();
        return service.convert(id, payments, body.safetyConfirmed(), key, ifMatch);
    }
}
