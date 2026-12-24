package com.setupsworks.marunthagam.modules.sales.web;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.service.OrderFulfilmentService;
import com.setupsworks.marunthagam.modules.sales.service.OrderFulfilmentService.InvoiceLine;
import com.setupsworks.marunthagam.modules.sales.service.OrderFulfilmentService.Invoiced;
import com.setupsworks.marunthagam.modules.sales.service.OrderFulfilmentService.PendingPage;
import com.setupsworks.marunthagam.modules.sales.service.OrderFulfilmentService.PickList;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Pending orders, pick list and invoice from an order (WHS-02). Permissions are checked in the service. */
@RestController
@RequestMapping(path = "/api/v1/sales-orders", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Order fulfilment", description = "Pending orders, pick lists and invoices raised from an order (partial fulfilment).")
class OrderFulfilmentController {

    @Schema(name = "OrderInvoiceLineRequest")
    record LineRequest(UUID orderLineId, UUID batchId, @Size(max = 12) String qty, @Size(max = 12) String freeQty) {
    }

    @Schema(name = "OrderInvoiceRequest")
    record InvoiceRequest(UUID pharmacistId, @Size(max = 50) String paymentMode, List<LineRequest> lines) {
    }

    private final OrderFulfilmentService service;

    OrderFulfilmentController(OrderFulfilmentService service) {
        this.service = service;
    }

    @Operation(operationId = "listPendingSalesOrders", summary = "Confirmed orders with something still pending, oldest first",
            description = "Needs sales.order.view; limited to the branches the person works at. An order is pending while ordered (and free) quantity exceeds what its live invoice lines hold; "
                    + "an order with nothing pending is left out. status NOT_STARTED (nothing invoiced yet) or PARTIAL (a backorder). q searches order number and customer (2+ characters).")
    @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = PendingPage.class)))
    @ApiResponse(responseCode = "400", description = "SALES_SEARCH_TOO_SHORT")
    @ApiResponse(responseCode = "404", description = "SALES_ORDER_BRANCH_NOT_FOUND")
    @GetMapping("/pending")
    PendingPage pending(@RequestParam(required = false) UUID customerId, @RequestParam(required = false) UUID branchId, @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.pending(customerId, branchId, q, page, size);
    }

    @Operation(operationId = "salesOrderPickList", summary = "Pick list of a confirmed order",
            description = "Needs sales.order.fulfil. For each line with something pending: what to pick, from which batches (earliest expiry first, up to what each holds) and the shortfall that stays a backorder.")
    @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = PickList.class)))
    @ApiResponse(responseCode = "404", description = "SALES_ORDER_NOT_FOUND")
    @GetMapping("/{id}/pick-list")
    PickList pickList(@PathVariable UUID id) {
        return service.pickList(id);
    }

    @Operation(operationId = "invoiceSalesOrder", summary = "Raise and post a wholesale invoice from the pending lines of an order",
            description = "Needs sales.order.fulfil, sales.invoice.create and sales.invoice.post; Idempotency-Key makes a retry safe. Each line names an order line, a batch and the paid and free quantity to invoice now "
                    + "(never more than is pending). The order's agreed rate and discount are carried as the invoice discount against the batch's MRP (never below 0), the free quantity goes on as a line at 100% discount. "
                    + "Posts the invoice (stock leaves, GST, ledger) and re-makes the order's stock reservation for what is left. The rest stays a backorder.")
    @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = Invoiced.class)))
    @ApiResponse(responseCode = "400", description = "SALES_ORDER_INVOICE_LINES_REQUIRED, SALES_ORDER_QTY_INVALID, plus the invoice's own field errors (pharmacist, template)")
    @ApiResponse(responseCode = "409", description = "SALES_ORDER_NOT_CONFIRMED, SALES_ORDER_INVOICE_REPLAYED")
    @ApiResponse(responseCode = "422", description = "SALES_ORDER_QTY_EXCEEDS_PENDING, SALES_ORDER_BATCH_INVALID, and the invoice's own refusals (INVENTORY_INSUFFICIENT_STOCK)")
    @PostMapping("/{id}/invoice")
    Invoiced invoice(@PathVariable UUID id, @RequestBody InvoiceRequest body, @RequestHeader(name = "Idempotency-Key", required = false) UUID key) {
        List<InvoiceLine> lines = body.lines() == null ? null : body.lines().stream().map(l -> new InvoiceLine(l.orderLineId(), l.batchId(), l.qty(), l.freeQty())).toList();
        return service.invoice(id, body.pharmacistId(), body.paymentMode(), lines, key);
    }
}
