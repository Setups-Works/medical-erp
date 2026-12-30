package com.setupsworks.marunthagam.modules.sales.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.service.WholesaleInvoiceService;
import com.setupsworks.marunthagam.modules.sales.service.WholesaleInvoiceService.DispatchCommand;
import com.setupsworks.marunthagam.modules.sales.service.WholesaleInvoiceService.DispatchView;
import com.setupsworks.marunthagam.modules.sales.service.WholesaleInvoiceService.EInvoiceView;
import com.setupsworks.marunthagam.modules.sales.service.WholesaleInvoiceService.InvoiceView;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The wholesale invoice page (/wholesale/invoices/[id], WHS-06 / WHS-15 / WHS-16 / DOC-06). Permissions are checked in the service. */
@RestController
@RequestMapping(path = "/api/v1/wholesale/invoices", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Wholesale invoice", description = "A posted invoice with dispatch details, additional charges, the combined distributor bill and the e-invoice.")
class WholesaleInvoiceController {

    @Schema(name = "WholesaleDispatchRequest")
    record DispatchRequest(@Size(max = 40) String orderNo, @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate orderDate, @Size(max = 30) String lrNo,
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate lrDate, UUID transporterId, @Size(max = 200) String transporterName, @Size(max = 20) String vehicleNo, Integer cases,
            @Size(max = 14) String weightKg) {
    }

    private final WholesaleInvoiceService service;

    WholesaleInvoiceController(WholesaleInvoiceService service) {
        this.service = service;
    }

    @Operation(operationId = "wholesaleInvoiceOptions", summary = "The kinds of additional charge and the GST treatment on them")
    @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = WholesaleInvoiceService.Options.class)))
    @GetMapping("/options")
    WholesaleInvoiceService.Options options() {
        return service.options();
    }

    @Operation(operationId = "getWholesaleInvoice", summary = "A posted invoice with its dispatch details, charges, combined bill and e-invoice state",
            description = "Needs sales.invoice.view. combined: the invoice's sales lines, the posted credit notes made against it (sales return, breakage / expiry return, by return reason), its replacement lines and the additional charges, "
                    + "with netPayable = the invoice total less the credit notes. einvoice says whether e-invoicing applies (turnover above the limit), is switched on, and why one can't be made now.")
    @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = InvoiceView.class)))
    @ApiResponse(responseCode = "404", description = "SALES_INVOICE_NOT_FOUND (also another business's, or a draft)")
    @GetMapping("/{id}")
    InvoiceView get(@PathVariable UUID id) {
        return service.get(id);
    }

    @Operation(operationId = "saveWholesaleDispatch", summary = "Set or correct the dispatch details of a posted invoice",
            description = "Needs sales.invoice.dispatch. Order no. and date, L.R. no. and date, transporter (from the masters, or a name), vehicle no., number of cases and weight in kg; every field is optional. The first save needs no If-Match; "
                    + "later ones carry the dispatch version. Printed on the invoice and kept for the e-way bill.")
    @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = DispatchView.class)))
    @ApiResponse(responseCode = "400", description = "SALES_DISPATCH_*, SALES_CHALLAN_VEHICLE_INVALID, SALES_CHALLAN_LR_INVALID, SALES_CHALLAN_LR_DATE_INVALID")
    @ApiResponse(responseCode = "409", description = "SALES_INVOICE_NOT_POSTED, COMMON_VERSION_CONFLICT")
    @PutMapping("/{id}/dispatch")
    DispatchView dispatch(@PathVariable UUID id, @RequestBody DispatchRequest body, @RequestHeader(name = "If-Match", required = false) String ifMatch) {
        return service.saveDispatch(id, new DispatchCommand(body.orderNo(), body.orderDate(), body.lrNo(), body.lrDate(), body.transporterId(), body.transporterName(), body.vehicleNo(), body.cases(), body.weightKg()), ifMatch);
    }

    @Operation(operationId = "makeWholesaleEInvoice", summary = "Make the e-invoice (IRN and QR) of a posted invoice",
            description = "Needs sales.invoice.einvoice. Refused unless e-invoicing is switched on (einvoice.enabled, off by default) and a provider is chosen (einvoice.provider), the invoice is posted, the customer has a GSTIN "
                    + "and the invoice has everything the e-invoice schema needs (your GSTIN and address, the customer's address, an HSN on every medicine). Sends the invoice to the provider and stores the IRN, "
                    + "acknowledgement and signed QR on the invoice. The TEST provider's IRNs are not registered anywhere. Marunthagam prepares e-invoices; it does not claim to file anything.")
    @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = EInvoiceView.class)))
    @ApiResponse(responseCode = "409", description = "EINVOICE_ALREADY_MADE, SALES_INVOICE_NOT_POSTED")
    @ApiResponse(responseCode = "422", description = "EINVOICE_NOT_ENABLED, EINVOICE_PROVIDER_NOT_SET, EINVOICE_BUYER_NOT_REGISTERED, EINVOICE_DATA_MISSING")
    @PostMapping("/{id}/einvoice")
    EInvoiceView einvoice(@PathVariable UUID id) {
        return service.generateEInvoice(id);
    }

    @Schema(name = "EInvoiceCancelRequest")
    record CancelRequest(@NotBlank(message = "Choose why it is cancelled.") @Size(max = 40) String reason, @NotBlank(message = "Write a short note.") @Size(max = 100) String remark) {
    }

    @Operation(operationId = "cancelWholesaleEInvoice", summary = "Cancel the e-invoice of an invoice within the portal's window",
            description = "Needs sales.invoice.einvoice. Goes to the provider that made it. The bill stays posted and keeps the IRN; make a credit note to take the sale back. The same number can't get another e-invoice.")
    @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = EInvoiceView.class)))
    @ApiResponse(responseCode = "400", description = "EINVOICE_CANCEL_REASON_INVALID, EINVOICE_CANCEL_REMARK_INVALID")
    @ApiResponse(responseCode = "409", description = "EINVOICE_NOT_MADE, EINVOICE_CANCELLED, EINVOICE_CANCEL_TOO_LATE, EINVOICE_HAS_EWAY_BILL")
    @PostMapping("/{id}/einvoice/cancel")
    EInvoiceView cancelEinvoice(@PathVariable UUID id, @Valid @RequestBody CancelRequest body) {
        return service.cancelEInvoice(id, body.reason(), body.remark());
    }
}
