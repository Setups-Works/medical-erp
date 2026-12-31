package com.setupsworks.marunthagam.modules.taxation.web;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.taxation.dto.request.CancelTransferInvoiceRequest;
import com.setupsworks.marunthagam.modules.taxation.dto.response.TransferInvoiceResponse;
import com.setupsworks.marunthagam.modules.taxation.service.TransferInvoiceService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The tax invoice of a stock transfer between two GSTINs. Permissions are checked here. */
@Tag(name = "Transfer tax invoices")
@RestController
@RequestMapping(path = "/api/v1/stock-transfers/{id}/tax-invoice", produces = MediaType.APPLICATION_JSON_VALUE)
class TransferInvoiceController {

    private static final String VIEW = "inventory.transfer.view";
    private static final String MANAGE = "inventory.transfer.manage";

    private final TransferInvoiceService service;

    TransferInvoiceController(TransferInvoiceService service) {
        this.service = service;
    }

    @Operation(operationId = "getTransferInvoice", summary = "The tax invoice of a transfer (the live one, else the last cancelled)", description = "Needs inventory.transfer.view.")
    @ApiResponse(responseCode = "200", description = "The invoice")
    @ApiResponse(responseCode = "404", description = "INVENTORY_TRANSFER_NOT_FOUND, TAXATION_TRANSFER_INVOICE_NOT_FOUND")
    @GetMapping
    @RequiresPermission(VIEW)
    TransferInvoiceResponse get(@PathVariable UUID id) {
        return service.get(id);
    }

    @Operation(operationId = "postTransferInvoice", summary = "Make and post the tax invoice of a transfer between two GSTINs",
            description = "Needs inventory.transfer.manage at the sending branch. Dated today, numbered from that branch's TTI series, valued at the batches' purchase rate, "
                    + "at each HSN's GST rate of the day: IGST across states, else CGST and SGST. Posts the books of both branches. Asking again returns the first invoice.")
    @ApiResponse(responseCode = "200", description = "The invoice")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED, TAXATION_TRANSFER_NOT_YOUR_BRANCH")
    @ApiResponse(responseCode = "409", description = "TAXATION_TRANSFER_CANCELLED, TENANCY_NUMBER_SERIES_MISSING")
    @ApiResponse(responseCode = "422", description = "TAXATION_TRANSFER_SAME_GSTIN, _SENDER_NOT_REGULAR, _RECEIVER_NO_CREDIT, _RATE_MISSING, _NO_VALUE, _NO_FINANCIAL_YEAR")
    @PostMapping
    @RequiresPermission(MANAGE)
    TransferInvoiceResponse post(@PathVariable UUID id) {
        return service.post(id);
    }

    @Operation(operationId = "cancelTransferInvoice", summary = "Cancel the tax invoice of a transfer that is still in transit",
            description = "Only in the month it was made. The books of both branches are reversed; the number stays used.")
    @ApiResponse(responseCode = "200", description = "The cancelled invoice")
    @ApiResponse(responseCode = "409", description = "TAXATION_TRANSFER_RECEIVED, TAXATION_TRANSFER_PERIOD_PASSED")
    @PostMapping(path = "/cancel", consumes = MediaType.APPLICATION_JSON_VALUE)
    @RequiresPermission(MANAGE)
    TransferInvoiceResponse cancel(@PathVariable UUID id, @Valid @RequestBody CancelTransferInvoiceRequest body) {
        return service.cancel(id, body);
    }
}
