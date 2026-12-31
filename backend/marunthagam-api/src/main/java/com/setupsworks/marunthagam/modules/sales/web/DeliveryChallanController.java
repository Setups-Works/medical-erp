package com.setupsworks.marunthagam.modules.sales.web;

import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.sales.domain.DeliveryChallanRules;
import com.setupsworks.marunthagam.modules.sales.domain.SalesOrderRules;
import com.setupsworks.marunthagam.modules.sales.dto.request.OrderInvoiceLineRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.OrderInvoicedResponse;
import com.setupsworks.marunthagam.modules.sales.service.ChallanInvoiceService;
import com.setupsworks.marunthagam.modules.sales.service.DeliveryChallanService;
import com.setupsworks.marunthagam.modules.sales.service.DeliveryChallanService.ChallanDetail;
import com.setupsworks.marunthagam.modules.sales.service.DeliveryChallanService.ChallanOptions;
import com.setupsworks.marunthagam.modules.sales.service.DeliveryChallanService.ChallanPage;
import com.setupsworks.marunthagam.modules.sales.service.DeliveryChallanService.Created;
import com.setupsworks.marunthagam.modules.sales.service.DeliveryChallanService.Pending;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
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

/**
 * Delivery challans and dispatch (DOC-01, WHS-05, WHS-20). Thin: validates the request, calls the service, maps nothing.
 * Permissions are checked in the service; the tenant comes from the token only.
 */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/delivery-challans", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Delivery challans", description = "The goods of a confirmed sales order packed into parcels, handed to a "
        + "transporter and acknowledged. Not a tax document and no stock moves. Status: PACKED, DISPATCHED, DELIVERED, "
        + "CANCELLED. Quantities are decimal text with 3 decimals.")
class DeliveryChallanController {

    private final DeliveryChallanService service;
    private final ChallanInvoiceService invoicing;

    DeliveryChallanController(DeliveryChallanService service, ChallanInvoiceService invoicing) {
        this.service = service;
        this.invoicing = invoicing;
    }

    @Operation(summary = "Delivery challans (page envelope)",
            description = "Challans of every branch of the tenant, newest first. Filters (all optional): status, "
                    + "customerId, branchId, orderId, q (challan number, order number, customer name or L.R. number, 2+ "
                    + "characters), from / to (challan date, inclusive). Needs sales.challan.view.")
    @ApiResponse(responseCode = "200", description = "One page of challans")
    @ApiResponse(responseCode = "400", description = "SALES_SEARCH_TOO_SHORT, SALES_CHALLAN_STATUS_INVALID, "
            + "SALES_CHALLAN_DATE_RANGE_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    ChallanPage list(@RequestParam(required = false) @Size(max = 20) String status,
            @RequestParam(required = false) UUID customerId, @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) UUID orderId, @RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(200) int size) {
        return service.list(new DeliveryChallanService.Filters(status, customerId, branchId, orderId, q, from, to), page,
                size);
    }

    @Operation(summary = "What the pack and dispatch screens need",
            description = "The branches the person works at, the limits (lines, parcels, notes, reason) and the "
                    + "statuses. Needs sales.challan.manage.")
    @ApiResponse(responseCode = "200", description = "Options")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/options")
    ChallanOptions options() {
        return service.options();
    }

    @Operation(summary = "What is left to pack on a sales order",
            description = "Every order line with the quantity and free quantity ordered, already on live (not "
                    + "cancelled) challans, and left. Also the backorder view of a partly packed order. Needs "
                    + "sales.challan.manage.")
    @ApiResponse(responseCode = "200", description = "The order's lines")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "SALES_ORDER_NOT_FOUND (also another tenant's order)")
    @GetMapping("/pending/{orderId}")
    Pending pending(@PathVariable UUID orderId) {
        return service.pending(orderId);
    }

    @Operation(summary = "One delivery challan with its lines",
            description = "ETag = the version; send it back in If-Match to dispatch, deliver or cancel. Needs "
                    + "sales.challan.view.")
    @ApiResponse(responseCode = "200", description = "The challan")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "SALES_CHALLAN_NOT_FOUND (also another tenant's challan)")
    @GetMapping("/{id}")
    ResponseEntity<ChallanDetail> get(@PathVariable UUID id) {
        ChallanDetail c = service.get(id);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(c.version())).body(c);
    }

    @Operation(summary = "Pack a confirmed order into a delivery challan",
            description = "Needs sales.challan.manage. The order must be CONFIRMED and at a branch the person works "
                    + "at. Per line, quantity (above 0, below 100000) and free quantity may not pass what is left on "
                    + "the order after the live challans. Takes the next number of the order's branch's Delivery "
                    + "challan series for the financial year of today, in the same transaction. Send an "
                    + "Idempotency-Key (UUID): repeating the request with the same key returns the same challan (200).")
    @ApiResponse(responseCode = "201", description = "Created; Location and ETag set")
    @ApiResponse(responseCode = "200", description = "Replay of an earlier create with the same Idempotency-Key")
    @ApiResponse(responseCode = "400", description = "Field errors, SALES_CHALLAN_LINES_REQUIRED, "
            + "SALES_CHALLAN_TOO_MANY_LINES, SALES_CHALLAN_PARCELS_INVALID, SALES_ORDER_QTY_INVALID, "
            + "SALES_ORDER_FREE_QTY_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "SALES_ORDER_NOT_FOUND, SALES_CHALLAN_LINE_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "TENANCY_NUMBER_SERIES_MISSING (no Delivery challan series for "
            + "the branch and year), TENANCY_NUMBER_SERIES_INACTIVE, TENANCY_NUMBER_SERIES_EXHAUSTED")
    @ApiResponse(responseCode = "422", description = "SALES_CHALLAN_ORDER_NOT_CONFIRMED, SALES_CHALLAN_BRANCH_INVALID, "
            + "SALES_CHALLAN_QTY_EXCEEDS_ORDER, SALES_CHALLAN_DUPLICATE_LINE, SALES_CHALLAN_NO_FINANCIAL_YEAR, "
            + "COMMON_IDEMPOTENCY_MISMATCH")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<ChallanDetail> create(@Valid @RequestBody CreateRequest r,
            @Parameter(description = "Client-generated UUID; repeat it when retrying the same create")
            @RequestHeader(name = "Idempotency-Key", required = false) UUID idempotencyKey) {
        Created created = service.create(new DeliveryChallanService.NewChallan(r.orderId(), r.parcels(), r.notes(),
                r.lines().stream().map(l -> new DeliveryChallanService.NewLine(l.orderLineId(), l.qty(), l.freeQty()))
                        .toList()),
                idempotencyKey);
        ChallanDetail c = created.challan();
        ResponseEntity.BodyBuilder res = created.replayed() ? ResponseEntity.ok()
                : ResponseEntity.status(HttpStatus.CREATED);
        return res.location(URI.create("/api/v1/delivery-challans/" + c.id()))
                .header(HttpHeaders.ETAG, Versions.etag(c.version())).body(c);
    }

    @Operation(summary = "Dispatch a packed challan",
            description = "PACKED to DISPATCHED. Transporter, vehicle number, L.R. number and L.R. date are all "
                    + "optional (own delivery needs none); an L.R. date needs an L.R. number and is not before the "
                    + "challan date. If-Match = the version. Needs sales.challan.manage.")
    @ApiResponse(responseCode = "200", description = "Dispatched; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "SALES_CHALLAN_VEHICLE_INVALID, SALES_CHALLAN_LR_INVALID, "
            + "SALES_CHALLAN_LR_DATE_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "SALES_CHALLAN_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, SALES_CHALLAN_NOT_PACKED")
    @ApiResponse(responseCode = "422", description = "SALES_CHALLAN_TRANSPORTER_INVALID")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PostMapping(path = "/{id}/dispatch", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<ChallanDetail> dispatch(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody DispatchRequest r) {
        ChallanDetail c = service.dispatch(id,
                new DeliveryChallanService.Dispatch(r.transporterId(), r.vehicleNo(), r.lrNo(), r.lrDate()), ifMatch);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(c.version())).body(c);
    }

    @Operation(summary = "Add or correct the L.R. number of a dispatched challan",
            description = "The L.R. number often arrives after the lorry has left. Only while DISPATCHED. If-Match = "
                    + "the version. Needs sales.challan.manage.")
    @ApiResponse(responseCode = "200", description = "Updated; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "SALES_CHALLAN_LR_INVALID, SALES_CHALLAN_LR_DATE_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "SALES_CHALLAN_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, SALES_CHALLAN_NOT_DISPATCHED")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PostMapping(path = "/{id}/lr", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<ChallanDetail> lr(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody LrRequest r) {
        ChallanDetail c = service.updateLr(id, r.lrNo(), r.lrDate(), ifMatch);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(c.version())).body(c);
    }

    @Operation(summary = "Mark a dispatched challan delivered",
            description = "DISPATCHED to DELIVERED with who received the parcels (1 to 100 characters). If-Match = the "
                    + "version. Needs sales.challan.manage.")
    @ApiResponse(responseCode = "200", description = "Delivered; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "SALES_CHALLAN_RECEIVED_BY_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "SALES_CHALLAN_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, SALES_CHALLAN_NOT_DISPATCHED")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PostMapping(path = "/{id}/deliver", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<ChallanDetail> deliver(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody DeliverRequest r) {
        ChallanDetail c = service.deliver(id, r.receivedBy(), ifMatch);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(c.version())).body(c);
    }

    @Operation(summary = "Cancel a packed challan",
            description = "PACKED to CANCELLED with a reason (1 to 200 characters); its quantities go back to the "
                    + "order. A dispatched challan can't be cancelled. If-Match = the version. Needs "
                    + "sales.challan.manage.")
    @ApiResponse(responseCode = "200", description = "Cancelled; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "SALES_CHALLAN_REASON_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "SALES_CHALLAN_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, SALES_CHALLAN_NOT_CANCELLABLE")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PostMapping(path = "/{id}/cancel", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<ChallanDetail> cancel(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody CancelRequest r) {
        ChallanDetail c = service.cancel(id, r.reason(), ifMatch);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(c.version())).body(c);
    }

    @Operation(operationId = "deliveryChallanInvoicePlan", summary = "What an invoice for these challans would hold",
            description = "The challans of the same order that can still be billed (dispatched or delivered, on no live invoice), and for the chosen ones "
                    + "(challanIds; just this one when left out) each medicine with exactly the quantity sent, split over batches earliest expiry first. shortfall is what "
                    + "no batch in stock covers; overOrder is what the order has no longer pending (it was invoiced another way). ready says it can be invoiced. "
                    + "Needs sales.order.fulfil.")
    @ApiResponse(responseCode = "200", description = "The plan")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "SALES_CHALLAN_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "SALES_CHALLAN_ALREADY_INVOICED, SALES_CHALLAN_NOT_SENT")
    @ApiResponse(responseCode = "422", description = "SALES_CHALLAN_ORDER_MIXED")
    @GetMapping("/{id}/invoice-plan")
    ChallanInvoiceService.Plan invoicePlan(@PathVariable UUID id, @RequestParam(required = false) @Size(max = 50) List<UUID> challanIds) {
        return invoicing.plan(id, challanIds);
    }

    @Operation(operationId = "invoiceDeliveryChallans", summary = "Raise and post one wholesale invoice for one or more challans of an order",
            description = "The lines must add up to exactly the paid and free quantity the challans carried, per order line; only the batches are chosen here. Posts the "
                    + "invoice (stock leaves, GST, ledger) at the order's agreed rates and ties the challans to it, so they are never billed again. The same Idempotency-Key "
                    + "returns the first invoice. Needs sales.order.fulfil, sales.invoice.create and sales.invoice.post.")
    @ApiResponse(responseCode = "200", description = "The invoice")
    @ApiResponse(responseCode = "400", description = "SALES_CHALLAN_CHOOSE, SALES_ORDER_INVOICE_LINES_REQUIRED, SALES_ORDER_QTY_INVALID, plus the invoice's own field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "SALES_CHALLAN_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "SALES_CHALLAN_ALREADY_INVOICED, SALES_CHALLAN_NOT_SENT, SALES_ORDER_NOT_CONFIRMED")
    @ApiResponse(responseCode = "422", description = "SALES_CHALLAN_ORDER_MIXED, SALES_CHALLAN_INVOICE_QTY_MISMATCH, SALES_ORDER_QTY_EXCEEDS_PENDING, SALES_ORDER_BATCH_INVALID, and the invoice's own refusals")
    @PostMapping(path = "/invoice", consumes = MediaType.APPLICATION_JSON_VALUE)
    OrderInvoicedResponse invoice(@Valid @RequestBody InvoiceRequest r, @RequestHeader(name = "Idempotency-Key", required = false) UUID key) {
        return invoicing.invoice(r.challanIds(), r.pharmacistId(), r.paymentMode(),
                r.lines().stream().map(l -> new OrderInvoiceLineRequest(l.orderLineId(), l.batchId(), l.qty(), l.freeQty())).toList(), key);
    }

    @Schema(name = "DeliveryChallanInvoiceRequest")
    record InvoiceRequest(@NotEmpty @Size(max = 50) List<@NotNull UUID> challanIds, UUID pharmacistId, @Size(max = 50) String paymentMode,
            @NotEmpty @Size(max = 500) @Valid List<InvoiceLineRequest> lines) {
    }

    @Schema(name = "DeliveryChallanInvoiceLineRequest")
    record InvoiceLineRequest(@NotNull UUID orderLineId, @NotNull UUID batchId, @Size(max = 12) String qty, @Size(max = 12) String freeQty) {
    }

    @Schema(name = "DeliveryChallanCreateRequest")
    record CreateRequest(
            @NotNull UUID orderId,
            @NotNull @Min(1) @Max(DeliveryChallanRules.PARCELS_MAX) @Schema(description = "Number of parcels (cases)") Integer parcels,
            @Size(max = DeliveryChallanRules.NOTES_MAX) String notes,
            @NotEmpty @Valid List<LineRequest> lines) {
    }

    @Schema(name = "DeliveryChallanLineRequest")
    record LineRequest(
            @NotNull UUID orderLineId,
            @NotNull @Pattern(regexp = SalesOrderRules.QTY_PATTERN, message = SalesOrderRules.QTY_MESSAGE)
            @Schema(description = "Decimal text, e.g. \"10\" or \"2.5\"") String qty,
            @Pattern(regexp = SalesOrderRules.QTY_PATTERN, message = SalesOrderRules.FREE_MESSAGE)
            @Schema(description = "Free quantity, decimal text; leave out for none") String freeQty) {
    }

    @Schema(name = "DeliveryChallanDispatchRequest")
    record DispatchRequest(
            @Schema(description = "A transporter of the master; leave out for own delivery") UUID transporterId,
            @Size(max = 20) @Schema(description = "Vehicle number, e.g. TN 09 AB 1234") String vehicleNo,
            @Size(max = DeliveryChallanRules.LR_MAX) String lrNo,
            @Schema(description = "Not before the challan date") LocalDate lrDate) {
    }

    @Schema(name = "DeliveryChallanLrRequest")
    record LrRequest(@NotNull @Size(min = 1, max = DeliveryChallanRules.LR_MAX) String lrNo,
            @Schema(description = "Not before the challan date") LocalDate lrDate) {
    }

    @Schema(name = "DeliveryChallanDeliverRequest")
    record DeliverRequest(@NotNull @Size(min = 1, max = DeliveryChallanRules.RECEIVED_BY_MAX) String receivedBy) {
    }

    @Schema(name = "DeliveryChallanCancelRequest")
    record CancelRequest(@NotNull @Size(max = DeliveryChallanRules.REASON_MAX) String reason) {
    }
}
