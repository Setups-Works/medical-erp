package com.setupsworks.marunthagam.modules.sales.web;

import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.sales.dto.request.QuotationCancelRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.QuotationConvertRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.QuotationCreateRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.PosQuoteResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.QuotationConvertedResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.QuotationDetailResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.QuotationOptionsResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.QuotationPageResponse;
import com.setupsworks.marunthagam.modules.sales.service.QuotationService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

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

/** Quotations (/sales/quotations, POS-19). The permission is checked here. */
@RestController
@RequestMapping(path = "/api/v1/sales/quotations", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("sales.quotation.view")
@Tag(name = "Quotations", description = "Priced offers convertible to a POS bill.")
class QuotationController {

    private final QuotationService service;

    QuotationController(QuotationService service) {
        this.service = service;
    }

    @Operation(operationId = "quotationOptions", summary = "Branches, statuses and limits for the quotations screen")
    @GetMapping("/options")
    QuotationOptionsResponse options() {
        return service.options();
    }

    @Operation(operationId = "listQuotations", summary = "Quotations, newest first",
            description = "Needs sales.quotation.view; limited to the branches the person works at. status OPEN (valid, not yet billed) | EXPIRED (open past its date) | CONVERTED | CANCELLED | ALL (default); "
                    + "q searches the number and the customer name (2+ characters).")
    @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = QuotationPageResponse.class)))
    @ApiResponse(responseCode = "400", description = "SALES_QUOTATION_STATUS_INVALID, SALES_QUOTATION_SEARCH_TOO_SHORT")
    @ApiResponse(responseCode = "404", description = "SALES_QUOTATION_BRANCH_NOT_FOUND")
    @GetMapping
    QuotationPageResponse list(@RequestParam(required = false) String status, @RequestParam(required = false) UUID branchId, @RequestParam(required = false) String q, @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(status, branchId, q, page, size);
    }

    @Operation(operationId = "getQuotation", summary = "One quotation with its priced lines")
    @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = QuotationDetailResponse.class)))
    @ApiResponse(responseCode = "404", description = "SALES_QUOTATION_NOT_FOUND (also another business's)")
    @GetMapping("/{id}")
    ResponseEntity<QuotationDetailResponse> get(@PathVariable UUID id) {
        QuotationDetailResponse d = service.get(id);
        return ResponseEntity.ok().eTag("\"" + d.version() + "\"").body(d);
    }

    @Operation(operationId = "quoteQuotation", summary = "What a quotation being typed comes to",
            description = "The same prices, GST and totals as making it, from the counter engine. Saves nothing and takes no number. Needs sales.quotation.manage and sales.bill.create.")
    @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = PosQuoteResponse.class)))
    @ApiResponse(responseCode = "400", description = "SALES_QUOTATION_LINES_REQUIRED, SALES_QUOTATION_BRANCH_INVALID, plus the counter's line errors (SALES_POS_*)")
    @ApiResponse(responseCode = "404", description = "SALES_QUOTATION_PARTY_NOT_FOUND (also another business's)")
    @ApiResponse(responseCode = "422", description = "SALES_QUOTATION_PARTY_INACTIVE, SALES_QUOTATION_TOO_MANY_LINES")
    @RequiresPermission("sales.quotation.manage")
    @PostMapping("/quote")
    PosQuoteResponse quote(@RequestBody QuotationCreateRequest body) {
        return service.quote(body);
    }

    @Operation(operationId = "createQuotation", summary = "Make a quotation",
            description = "Needs sales.quotation.manage (and sales.bill.create, because the lines are priced by the counter engine). Idempotency-Key makes a retry return the first quotation. Each line: medicine, "
                    + "quantity in packs and/or loose, optional discount percent; the price, GST and totals are a snapshot of what the counter would bill now. validUntil defaults to the configured days ahead. "
                    + "Reserves no stock. A quotation is never edited: cancel it and make another.")
    @ApiResponse(responseCode = "201", description = "Created", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = QuotationDetailResponse.class)))
    @ApiResponse(responseCode = "400", description = "SALES_QUOTATION_LINES_REQUIRED, SALES_QUOTATION_VALIDITY_INVALID, SALES_QUOTATION_BRANCH_INVALID, SALES_QUOTATION_NOTES_INVALID, plus the counter's line errors (SALES_POS_*)")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "SALES_QUOTATION_PARTY_NOT_FOUND")
    @ApiResponse(responseCode = "422", description = "SALES_QUOTATION_PARTY_INACTIVE, SALES_QUOTATION_TOO_MANY_LINES, SALES_QUOTATION_NO_FINANCIAL_YEAR")
    @RequiresPermission("sales.quotation.manage")
    @PostMapping
    ResponseEntity<QuotationDetailResponse> create(@RequestBody QuotationCreateRequest body, @RequestHeader(name = "Idempotency-Key", required = false) UUID key) {
        QuotationDetailResponse d = service.create(body, key);
        return ResponseEntity.status(HttpStatus.CREATED).eTag("\"" + d.version() + "\"").body(d);
    }

    @Operation(operationId = "cancelQuotation", summary = "Cancel an open quotation", description = "Needs sales.quotation.manage; If-Match carries the version; a reason of 3 to 200 characters.")
    @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = QuotationDetailResponse.class)))
    @ApiResponse(responseCode = "409", description = "SALES_QUOTATION_NOT_OPEN, COMMON_VERSION_CONFLICT")
    @RequiresPermission("sales.quotation.manage")
    @PostMapping("/{id}/cancel")
    QuotationDetailResponse cancel(@PathVariable UUID id, @RequestBody QuotationCancelRequest body, @RequestHeader(name = "If-Match", required = false) String ifMatch) {
        return service.cancel(id, body, Versions.fromIfMatch(ifMatch));
    }

    @Operation(operationId = "convertQuotation", summary = "Convert an open quotation into a POS bill",
            description = "Needs sales.quotation.manage and sales.bill.create; If-Match carries the version and Idempotency-Key is required (it is the bill's key, so a retry never bills twice). Posts a real bill with the "
                    + "same medicines, quantities, discounts and customer at TODAY's price, tax and stock (priceChanged says the total differs from the quotation) and the payments given, "
                    + "then closes the quotation with the bill's number. An expired quotation is refused (422 SALES_QUOTATION_EXPIRED). Everything the counter refuses (no stock, credit limit, prescription) is refused here too, and nothing changes.")
    @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = QuotationConvertedResponse.class)))
    @ApiResponse(responseCode = "409", description = "SALES_QUOTATION_NOT_OPEN, COMMON_VERSION_CONFLICT")
    @ApiResponse(responseCode = "422", description = "SALES_QUOTATION_EXPIRED, and the counter's own refusals (SALES_POS_*)")
    @RequiresPermission("sales.quotation.manage")
    @PostMapping("/{id}/convert")
    QuotationConvertedResponse convert(@PathVariable UUID id, @RequestBody QuotationConvertRequest body, @RequestHeader(name = "If-Match", required = false) String ifMatch,
            @RequestHeader(name = "Idempotency-Key", required = false) UUID key) {
        return service.convert(id, body, key, Versions.fromIfMatch(ifMatch));
    }
}
