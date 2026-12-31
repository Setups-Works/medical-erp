package com.setupsworks.marunthagam.modules.purchase.web;

import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.purchase.domain.PurchaseOrderRules;
import com.setupsworks.marunthagam.modules.purchase.service.PurchaseOrderEmailService;
import com.setupsworks.marunthagam.modules.purchase.service.PurchaseOrderEmailService.OrderEmails;
import com.setupsworks.marunthagam.modules.purchase.service.PurchaseOrderService;
import com.setupsworks.marunthagam.modules.purchase.service.PurchaseOrderService.Created;
import com.setupsworks.marunthagam.modules.purchase.service.PurchaseOrderService.OrderDetail;
import com.setupsworks.marunthagam.modules.purchase.service.PurchaseOrderService.OrderOptions;
import com.setupsworks.marunthagam.modules.purchase.service.PurchaseOrderService.OrderPage;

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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Purchase orders (PUR-01, /purchase/orders and /purchase/orders/new). Thin: validates the request, calls the
 * service, maps nothing (the service returns the response records). Permissions are checked in the service; the tenant
 * comes from the token only, the branch is chosen among the person's own branches and checked server-side.
 */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/purchase-orders", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Purchase orders", description = "Orders placed with a supplier before the goods arrive. An order is not "
        + "a tax document: it has a quantity and an expected rate per medicine and a subtotal, no GST. Status: DRAFT, "
        + "ISSUED, CANCELLED. Money is decimal text with 4 decimals, quantities decimal text with 3.")
class PurchaseOrderController {

    private final PurchaseOrderService service;
    private final PurchaseOrderEmailService emails;

    PurchaseOrderController(PurchaseOrderService service, PurchaseOrderEmailService emails) {
        this.service = service;
        this.emails = emails;
    }

    @Operation(summary = "Purchase orders (page envelope)",
            description = "Orders of every branch of the tenant, newest first. Filters (all optional): status "
                    + "(DRAFT, ISSUED, CANCELLED), supplierId, branchId, q (order number or supplier name, 2+ "
                    + "characters), from / to (order date, inclusive). Needs purchase.order.view.")
    @ApiResponse(responseCode = "200", description = "One page of orders")
    @ApiResponse(responseCode = "400", description = "PURCHASE_SEARCH_TOO_SHORT, PURCHASE_ORDER_STATUS_INVALID, "
            + "PURCHASE_ORDER_DATE_RANGE_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    OrderPage list(@RequestParam(required = false) @Size(max = 20) String status,
            @RequestParam(required = false) UUID supplierId, @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(200) int size) {
        return service.list(new PurchaseOrderService.Filters(status, supplierId, branchId, q, from, to), page, size);
    }

    @Operation(summary = "What the new-order screen needs",
            description = "The branches the signed-in person may order for, the limits (maximum lines, notes and "
                    + "reason length) and the statuses. Needs purchase.order.manage.")
    @ApiResponse(responseCode = "200", description = "Options")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/options")
    OrderOptions options() {
        return service.options();
    }

    @Operation(summary = "One purchase order with its lines",
            description = "ETag = the version; send it back in If-Match to issue or cancel. Needs purchase.order.view.")
    @ApiResponse(responseCode = "200", description = "The order")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PURCHASE_ORDER_NOT_FOUND (also another tenant's order)")
    @GetMapping("/{id}")
    ResponseEntity<OrderDetail> get(@PathVariable UUID id) {
        OrderDetail order = service.get(id);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(order.version())).body(order);
    }

    @Operation(summary = "Create a purchase order (as a draft)",
            description = "Needs purchase.order.manage. Takes the next number of the branch's Purchase order series "
                    + "for the financial year of today, in the same transaction. The order date is today. "
                    + "branchId may be left out when the person works at one branch only. Quantity: above 0, below "
                    + "100000, up to 3 decimals. Rate (expected rate before GST): 0 or more, below 1000000, up to 4 "
                    + "decimals; the screen defaults it from GET /api/v1/suppliers/{id}/prices (agreedRate) but the "
                    + "server stores what is sent. Send an Idempotency-Key (UUID): repeating the request with the "
                    + "same key returns the same order (200) instead of a second one.")
    @ApiResponse(responseCode = "201", description = "Created; Location and ETag set")
    @ApiResponse(responseCode = "200", description = "Replay of an earlier create with the same Idempotency-Key")
    @ApiResponse(responseCode = "400", description = "Field errors, PURCHASE_ORDER_LINES_REQUIRED, "
            + "PURCHASE_ORDER_TOO_MANY_LINES, PURCHASE_ORDER_QTY_INVALID, PURCHASE_ORDER_RATE_INVALID, "
            + "PURCHASE_ORDER_EXPECTED_DATE_INVALID, PURCHASE_ORDER_BRANCH_REQUIRED, PURCHASE_ORDER_BRANCH_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PARTY_SUPPLIER_NOT_FOUND, PURCHASE_ORDER_ITEM_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "TENANCY_NUMBER_SERIES_MISSING (no Purchase order series for "
            + "the branch and year), TENANCY_NUMBER_SERIES_INACTIVE, TENANCY_NUMBER_SERIES_EXHAUSTED")
    @ApiResponse(responseCode = "422", description = "PURCHASE_ORDER_SUPPLIER_INACTIVE, PURCHASE_ORDER_ITEM_INACTIVE, "
            + "CATALOG_ITEM_DISCONTINUED, PURCHASE_ORDER_DUPLICATE_ITEM, PURCHASE_ORDER_NO_BRANCH, "
            + "PURCHASE_ORDER_NO_FINANCIAL_YEAR, COMMON_IDEMPOTENCY_MISMATCH")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<OrderDetail> create(@Valid @RequestBody CreateRequest r,
            @Parameter(description = "Client-generated UUID; repeat it when retrying the same create")
            @RequestHeader(name = "Idempotency-Key", required = false) UUID idempotencyKey) {
        Created created = service.create(new PurchaseOrderService.NewOrder(r.supplierId(), r.branchId(),
                r.expectedDate(), r.notes(),
                r.lines().stream().map(l -> new PurchaseOrderService.NewLine(l.itemId(), l.qty(), l.rate())).toList()),
                idempotencyKey);
        OrderDetail order = created.order();
        ResponseEntity.BodyBuilder res = created.replayed() ? ResponseEntity.ok()
                : ResponseEntity.status(HttpStatus.CREATED);
        return res.location(URI.create("/api/v1/purchase-orders/" + order.id()))
                .header(HttpHeaders.ETAG, Versions.etag(order.version())).body(order);
    }

    @Operation(summary = "Change a draft order",
            description = "DRAFT only. Replaces the supplier, expected date, notes and lines; the number, order date and "
                    + "branch stay. If-Match = the version. Needs purchase.order.manage and the order's branch. When "
                    + "the supplier or a line changes, an approval asked or given for the order is withdrawn.")
    @ApiResponse(responseCode = "200", description = "Saved; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "Field errors, PURCHASE_ORDER_LINES_REQUIRED, "
            + "PURCHASE_ORDER_TOO_MANY_LINES, PURCHASE_ORDER_QTY_INVALID, PURCHASE_ORDER_RATE_INVALID, "
            + "PURCHASE_ORDER_EXPECTED_DATE_INVALID, PURCHASE_ORDER_BRANCH_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PURCHASE_ORDER_NOT_FOUND, PARTY_SUPPLIER_NOT_FOUND, "
            + "PURCHASE_ORDER_ITEM_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, PURCHASE_ORDER_NOT_DRAFT, "
            + "TRADE_ORDER_NOT_EDITABLE")
    @ApiResponse(responseCode = "422", description = "PURCHASE_ORDER_SUPPLIER_INACTIVE, PURCHASE_ORDER_ITEM_INACTIVE, "
            + "CATALOG_ITEM_DISCONTINUED, PURCHASE_ORDER_DUPLICATE_ITEM")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<OrderDetail> update(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody UpdateRequest r) {
        OrderDetail order = service.update(id, new PurchaseOrderService.ChangedOrder(r.supplierId(), r.expectedDate(),
                r.notes(), r.lines().stream()
                        .map(l -> new PurchaseOrderService.NewLine(l.itemId(), l.qty(), l.rate())).toList()), ifMatch);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(order.version())).body(order);
    }

    @Operation(summary = "Emails sent for an order",
            description = "The supplier's email (null when there is none), whether this server can send email, and the "
                    + "last 20 attempts, newest first: SENT = the mail server took it, FAILED = it did not. Needs "
                    + "purchase.order.view.")
    @ApiResponse(responseCode = "200", description = "The supplier's email and the attempts")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PURCHASE_ORDER_NOT_FOUND")
    @GetMapping("/{id}/emails")
    OrderEmails listOrderEmails(@PathVariable UUID id) {
        return emails.emails(id);
    }

    @Operation(summary = "Email an issued order to the supplier",
            description = "To the email of the supplier's primary contact, never to an address in the request. Every "
                    + "attempt is recorded. Sending again is allowed. Needs purchase.order.manage.")
    @ApiResponse(responseCode = "200", description = "Sent; the updated list of attempts")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PURCHASE_ORDER_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "PURCHASE_ORDER_NOT_ISSUED")
    @ApiResponse(responseCode = "422", description = "PURCHASE_ORDER_NO_EMAIL, PURCHASE_ORDER_EMAIL_OFF")
    @ApiResponse(responseCode = "502", description = "PURCHASE_ORDER_EMAIL_FAILED (recorded as FAILED)")
    @PostMapping("/{id}/email")
    OrderEmails emailOrder(@PathVariable UUID id) {
        return emails.send(id);
    }

    @Operation(summary = "Issue a draft order",
            description = "DRAFT to ISSUED (the order is ready to send to the supplier). If-Match = the version. "
                    + "Needs purchase.order.manage.")
    @ApiResponse(responseCode = "200", description = "Issued; ETag = the new version")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PURCHASE_ORDER_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, PURCHASE_ORDER_NOT_DRAFT")
    @ApiResponse(responseCode = "422", description = "PURCHASE_ORDER_NO_LINES, PURCHASE_ORDER_SUPPLIER_INACTIVE, "
            + "PARTY_SUPPLIER_NOT_FOUND")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PostMapping("/{id}/issue")
    ResponseEntity<OrderDetail> issue(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        OrderDetail order = service.issue(id, ifMatch);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(order.version())).body(order);
    }

    @Operation(summary = "Cancel an order",
            description = "DRAFT or ISSUED to CANCELLED with a reason (1 to 200 characters). If-Match = the version. "
                    + "The order stays on record and can't be changed again. Needs purchase.order.manage.")
    @ApiResponse(responseCode = "200", description = "Cancelled; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "PURCHASE_ORDER_REASON_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PURCHASE_ORDER_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, PURCHASE_ORDER_NOT_CANCELLABLE")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PostMapping(path = "/{id}/cancel", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<OrderDetail> cancel(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody CancelRequest r) {
        OrderDetail order = service.cancel(id, r.reason(), ifMatch);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(order.version())).body(order);
    }

    /** Limits follow purchase_order (V202612031600); the number of lines is configuration, checked in the service. */
    @Schema(name = "PurchaseOrderCreateRequest")
    record CreateRequest(
            @NotNull UUID supplierId,
            @Schema(description = "Leave out when you work at one branch only") UUID branchId,
            @Schema(description = "Not before today") LocalDate expectedDate,
            @Size(max = PurchaseOrderRules.NOTES_MAX) String notes,
            @NotEmpty @Valid List<LineRequest> lines) {
    }

    /** The whole draft as it should now be; the branch is fixed because the number belongs to it. */
    @Schema(name = "PurchaseOrderUpdateRequest")
    record UpdateRequest(
            @NotNull UUID supplierId,
            @Schema(description = "Not before the order date") LocalDate expectedDate,
            @Size(max = PurchaseOrderRules.NOTES_MAX) String notes,
            @NotEmpty @Valid List<LineRequest> lines) {
    }

    @Schema(name = "PurchaseOrderLineRequest")
    record LineRequest(
            @NotNull UUID itemId,
            @NotNull @Pattern(regexp = PurchaseOrderRules.QTY_PATTERN, message = PurchaseOrderRules.QTY_MESSAGE)
            @Schema(description = "Decimal text, e.g. \"10\" or \"2.5\"") String qty,
            @NotNull @Pattern(regexp = PurchaseOrderRules.RATE_PATTERN, message = PurchaseOrderRules.RATE_MESSAGE)
            @Schema(description = "Expected rate before GST, decimal text, e.g. \"98.5\"") String rate) {
    }

    @Schema(name = "PurchaseOrderCancelRequest")
    record CancelRequest(@NotNull @Size(max = PurchaseOrderRules.REASON_MAX) String reason) {
    }
}
