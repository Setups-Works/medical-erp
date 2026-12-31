package com.setupsworks.marunthagam.modules.sales.web;

import java.time.LocalDate;

import com.setupsworks.marunthagam.modules.sales.dto.request.EInvoiceBulkRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.EInvoiceBulkResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.EInvoicePageResponse;
import com.setupsworks.marunthagam.modules.sales.service.EInvoiceManagementService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** E-invoice management (/gst/e-invoices, WHS-06 / GST-06). The permission is checked here. */
@RestController
@RequestMapping(path = "/api/v1/gst/e-invoices", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("sales.invoice.view")
@Tag(name = "E-invoice management", description = "Posted wholesale invoices and their e-invoice (IRN) state.")
class EInvoiceManagementController {

    private final EInvoiceManagementService service;

    EInvoiceManagementController(EInvoiceManagementService service) {
        this.service = service;
    }

    @Operation(operationId = "listEInvoices", summary = "Posted wholesale invoices with their e-invoice state",
            description = "Needs sales.invoice.view. status PENDING (to a registered customer, no IRN yet), MADE (has an IRN), NOT_REGISTERED (the customer has no GSTIN), CANCELLED or ALL (default). summary counts each state and says whether e-invoicing "
                    + "applies (turnover above the limit), is switched on, and which provider is chosen (Settings).")
    @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = EInvoicePageResponse.class)))
    @ApiResponse(responseCode = "400", description = "EINVOICE_STATUS_INVALID, EINVOICE_SEARCH_TOO_SHORT, EINVOICE_DATE_RANGE_INVALID")
    @GetMapping
    EInvoicePageResponse list(@RequestParam(required = false) String status, @RequestParam(required = false) String q, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to, @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(status, q, from, to, page, size);
    }

    @Operation(operationId = "makeEInvoices", summary = "Make the e-invoices of several invoices",
            description = "Needs sales.invoice.einvoice. 1 to 50 invoice ids; each is made on its own through the same rules as the single call, so a refusal (switched off, no provider, data missing, already made) is reported for that invoice only.")
    @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = EInvoiceBulkResponse.class)))
    @ApiResponse(responseCode = "400", description = "EINVOICE_BULK_SIZE_INVALID")
    @RequiresPermission("sales.invoice.einvoice")
    @PostMapping("/generate")
    EInvoiceBulkResponse generate(@RequestBody EInvoiceBulkRequest body) {
        return service.makeMany(body);
    }
}
