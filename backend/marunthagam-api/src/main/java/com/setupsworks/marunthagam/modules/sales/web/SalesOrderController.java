package com.setupsworks.marunthagam.modules.sales.web;

import java.net.URI;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.sales.domain.SalesOrderRules;
import com.setupsworks.marunthagam.modules.sales.service.SalesOrderService;
import com.setupsworks.marunthagam.modules.sales.service.SalesOrderService.Created;
import com.setupsworks.marunthagam.modules.sales.service.SalesOrderService.CustomerTerms;
import com.setupsworks.marunthagam.modules.sales.service.SalesOrderService.OrderDetail;
import com.setupsworks.marunthagam.modules.sales.service.SalesOrderService.OrderOptions;
import com.setupsworks.marunthagam.modules.sales.service.SalesOrderService.OrderPage;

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
 * Sales orders (WHS-01, /sales/orders). Thin: validates the request, calls the service, maps nothing (the service
 * returns the response records). Permissions are checked in the service; the tenant comes from the token only, the
 * branch is chosen among the person's own branches and checked server-side.
 */
// No @Validated: Spring MVC's own parameter validation answers a bad page / size with a 400 Problem.
@RestController
@RequestMapping(path = "/api/v1/sales-orders", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Sales orders", description = "What a customer or retailer asks for before the bill. An order is not "
        + "a tax document: it has a quantity, free quantity, rate and discount per medicine and a subtotal, no GST. Status: DRAFT, "
        + "CONFIRMED, CANCELLED. Money is decimal text with 4 decimals, quantities decimal text with 3.")
class SalesOrderController {

    private final SalesOrderService service;

    SalesOrderController(SalesOrderService service) {
        this.service = service;
    }

    @Operation(operationId = "listSalesOrderSources", summary = "Ways an order can come in, and which count as incoming (needs only sales.order.view)")
    @GetMapping("/sources")
    java.util.List<SalesOrderService.IncomingSource> sources() {
        return service.sources();
    }

    @Operation(summary = "Sales orders (page envelope)",
            description = "Orders of every branch of the tenant, newest first. Filters (all optional): status "
                    + "(DRAFT, CONFIRMED, CANCELLED), customerId, branchId, q (order number or customer name, 2+ "
                    + "characters), from / to (order date, inclusive), source (PHONE, WHATSAPP, VISIT, OTHER, Marunthagam), incoming=true (only the sources "
                    + "configured as incoming, meno.sales.order.incoming-sources, default PHONE, WHATSAPP, Marunthagam and PORTAL: the Retailer orders inbox). Needs sales.order.view.")
    @ApiResponse(responseCode = "200", description = "One page of orders")
    @ApiResponse(responseCode = "400", description = "SALES_SEARCH_TOO_SHORT, SALES_ORDER_STATUS_INVALID, "
            + "SALES_ORDER_DATE_RANGE_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping
    OrderPage list(@RequestParam(required = false) @Size(max = 20) String status,
            @RequestParam(required = false) UUID customerId, @RequestParam(required = false) UUID branchId,
            @RequestParam(required = false) @Size(max = 100) String q,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) @Size(max = 20) String source, @RequestParam(defaultValue = "false") boolean incoming,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "25") @Min(1) @Max(200) int size) {
        return service.list(new SalesOrderService.Filters(status, customerId, branchId, q, from, to, source, incoming), page, size);
    }

    @Operation(summary = "What the new-order screen needs",
            description = "The branches the signed-in person may order for, the limits (maximum lines, notes and "
                    + "reason length), the statuses and the ways an order can come in. Needs sales.order.manage.")
    @ApiResponse(responseCode = "200", description = "Options")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/options")
    OrderOptions options() {
        return service.options();
    }

    @Operation(summary = "A customer's credit position and discount terms",
            description = "Credit limit (null = none set), what they owe on credit bills, the value of their other "
                    + "confirmed orders, credit still available, and their default and maximum discount. Needs "
                    + "sales.order.manage.")
    @ApiResponse(responseCode = "200", description = "The terms")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PARTY_CUSTOMER_NOT_FOUND (also a supplier's or another tenant's id)")
    @GetMapping("/customer-terms/{customerId}")
    CustomerTerms customerTerms(@PathVariable UUID customerId) {
        return service.customerTerms(customerId);
    }

    @Operation(summary = "The rate on the customer's price list for one medicine", description = "Both null when "
            + "the customer's group has no active price list or the medicine is not on it. Needs sales.order.manage.")
    @ApiResponse(responseCode = "200", description = "The rate, if any")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @GetMapping("/customer-terms/{customerId}/rate")
    SalesOrderService.CustomerRate customerRate(@PathVariable UUID customerId, @RequestParam UUID itemId) {
        return service.customerRate(customerId, itemId);
    }

    @Operation(summary = "One sales order with its lines",
            description = "ETag = the version; send it back in If-Match to confirm or cancel. Needs sales.order.view.")
    @ApiResponse(responseCode = "200", description = "The order")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "SALES_ORDER_NOT_FOUND (also another tenant's order)")
    @GetMapping("/{id}")
    ResponseEntity<OrderDetail> get(@PathVariable UUID id) {
        OrderDetail order = service.get(id);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(order.version())).body(order);
    }

    @Operation(summary = "Create a sales order (as a draft)",
            description = "Needs sales.order.manage. Takes the next number of the branch's Sales order series "
                    + "for the financial year of today, in the same transaction. The order date is today. "
                    + "branchId may be left out when the person works at one branch only. Quantity: above 0, below "
                    + "100000, up to 3 decimals; free quantity 0 or more, same limits. Rate (agreed rate before GST): 0 "
                    + "or more, below 1000000, up to 4 decimals. Discount percentage 0 to 100, up to 2 decimals, and "
                    + "not above the customer's maximum discount. source is one of the order_source list. Send an Idempotency-Key (UUID): repeating the request with the "
                    + "same key returns the same order (200) instead of a second one.")
    @ApiResponse(responseCode = "201", description = "Created; Location and ETag set")
    @ApiResponse(responseCode = "200", description = "Replay of an earlier create with the same Idempotency-Key")
    @ApiResponse(responseCode = "400", description = "Field errors, SALES_ORDER_LINES_REQUIRED, "
            + "SALES_ORDER_TOO_MANY_LINES, SALES_ORDER_QTY_INVALID, SALES_ORDER_FREE_QTY_INVALID, SALES_ORDER_RATE_INVALID, "
            + "SALES_ORDER_DISCOUNT_INVALID, SALES_ORDER_SOURCE_INVALID, "
            + "SALES_ORDER_EXPECTED_DATE_INVALID, SALES_ORDER_BRANCH_REQUIRED, SALES_ORDER_BRANCH_INVALID")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PARTY_CUSTOMER_NOT_FOUND, SALES_ORDER_ITEM_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "TENANCY_NUMBER_SERIES_MISSING (no Sales order series for "
            + "the branch and year), TENANCY_NUMBER_SERIES_INACTIVE, TENANCY_NUMBER_SERIES_EXHAUSTED")
    @ApiResponse(responseCode = "422", description = "SALES_ORDER_CUSTOMER_INACTIVE, SALES_ORDER_ITEM_INACTIVE, SALES_ORDER_DISCOUNT_ABOVE_CAP, "
            + "CATALOG_ITEM_DISCONTINUED, SALES_ORDER_DUPLICATE_ITEM, SALES_ORDER_NO_BRANCH, "
            + "SALES_ORDER_NO_FINANCIAL_YEAR, COMMON_IDEMPOTENCY_MISMATCH")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<OrderDetail> create(@Valid @RequestBody CreateRequest r,
            @Parameter(description = "Client-generated UUID; repeat it when retrying the same create")
            @RequestHeader(name = "Idempotency-Key", required = false) UUID idempotencyKey) {
        Created created = service.create(new SalesOrderService.NewOrder(r.customerId(), r.branchId(),
                r.source(), r.expectedDate(), r.notes(), lines(r.lines())), idempotencyKey);
        OrderDetail order = created.order();
        ResponseEntity.BodyBuilder res = created.replayed() ? ResponseEntity.ok()
                : ResponseEntity.status(HttpStatus.CREATED);
        return res.location(URI.create("/api/v1/sales-orders/" + order.id()))
                .header(HttpHeaders.ETAG, Versions.etag(order.version())).body(order);
    }

    @Operation(summary = "Change a draft order",
            description = "Replaces the customer, source, expected date, notes and lines of a DRAFT order; amounts are "
                    + "worked out again under the rules of a new order. The number, branch and order date stay. If-Match = the "
                    + "version. Needs sales.order.manage.")
    @ApiResponse(responseCode = "200", description = "Changed; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "The field errors of a new order")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "SALES_ORDER_NOT_FOUND, PARTY_CUSTOMER_NOT_FOUND, SALES_ORDER_ITEM_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, SALES_ORDER_NOT_DRAFT, "
            + "SALES_ORDER_FROM_RETAILER (the retailer sent it from their own Marunthagam)")
    @ApiResponse(responseCode = "422", description = "SALES_ORDER_CUSTOMER_INACTIVE, SALES_ORDER_ITEM_INACTIVE, "
            + "SALES_ORDER_DISCOUNT_ABOVE_CAP, CATALOG_ITEM_DISCONTINUED, SALES_ORDER_DUPLICATE_ITEM")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<OrderDetail> update(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody UpdateRequest r) {
        OrderDetail order = service.update(id, new SalesOrderService.ChangedOrder(r.customerId(), r.source(),
                r.expectedDate(), r.notes(), lines(r.lines())), ifMatch);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(order.version())).body(order);
    }

    private static List<SalesOrderService.NewLine> lines(List<LineRequest> lines) {
        return lines.stream().map(l -> new SalesOrderService.NewLine(l.itemId(), l.qty(), l.freeQty(), l.rate(),
                l.discountPct())).toList();
    }

    @Operation(summary = "Confirm a draft order",
            description = "DRAFT to CONFIRMED after the credit check (what they owe + their other confirmed orders + "
                    + "this one against the limit; an active override lets one order through). If-Match = the version. "
                    + "Needs sales.order.manage. Sending it by email / WhatsApp is not built.")
    @ApiResponse(responseCode = "200", description = "Confirmed; ETag = the new version")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "SALES_ORDER_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, SALES_ORDER_NOT_DRAFT")
    @ApiResponse(responseCode = "422", description = "SALES_ORDER_NO_LINES, SALES_ORDER_CUSTOMER_INACTIVE, "
            + "SALES_CREDIT_LIMIT_EXCEEDED (over the credit limit and no override), PARTY_CUSTOMER_NOT_FOUND")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PostMapping("/{id}/confirm")
    ResponseEntity<OrderDetail> confirm(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        OrderDetail order = service.confirm(id, ifMatch);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(order.version())).body(order);
    }

    @Operation(summary = "Cancel an order",
            description = "DRAFT or CONFIRMED to CANCELLED with a reason (1 to 200 characters). If-Match = the version. "
                    + "The order stays on record and can't be changed again. Needs sales.order.manage.")
    @ApiResponse(responseCode = "200", description = "Cancelled; ETag = the new version")
    @ApiResponse(responseCode = "400", description = "SALES_ORDER_REASON_INVALID, field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "SALES_ORDER_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, SALES_ORDER_NOT_CANCELLABLE")
    @ApiResponse(responseCode = "428", description = "COMMON_PRECONDITION_REQUIRED (no If-Match)")
    @PostMapping(path = "/{id}/cancel", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<OrderDetail> cancel(@PathVariable UUID id,
            @RequestHeader(value = HttpHeaders.IF_MATCH, required = false) String ifMatch,
            @Valid @RequestBody CancelRequest r) {
        OrderDetail order = service.cancel(id, r.reason(), ifMatch);
        return ResponseEntity.ok().header(HttpHeaders.ETAG, Versions.etag(order.version())).body(order);
    }

    /** Limits follow sales_order (V202612201200); the number of lines is configuration, checked in the service. */
    @Schema(name = "SalesOrderCreateRequest")
    record CreateRequest(
            @NotNull UUID customerId,
            @Schema(description = "Leave out when you work at one branch only") UUID branchId,
            @NotNull @Size(max = 20) @Schema(description = "A code of the order_source list (GET /options)") String source,
            @Schema(description = "Not before today") LocalDate expectedDate,
            @Size(max = SalesOrderRules.NOTES_MAX) String notes,
            @NotEmpty @Valid List<LineRequest> lines) {
    }

    @Schema(name = "SalesOrderUpdateRequest")
    record UpdateRequest(
            @NotNull UUID customerId,
            @NotNull @Size(max = 20) @Schema(description = "A code of the order_source list (GET /options)") String source,
            @Schema(description = "Not before the order date") LocalDate expectedDate,
            @Size(max = SalesOrderRules.NOTES_MAX) String notes,
            @NotEmpty @Valid List<LineRequest> lines) {
    }

    @Schema(name = "SalesOrderLineRequest")
    record LineRequest(
            @NotNull UUID itemId,
            @NotNull @Pattern(regexp = SalesOrderRules.QTY_PATTERN, message = SalesOrderRules.QTY_MESSAGE)
            @Schema(description = "Decimal text, e.g. \"10\" or \"2.5\"") String qty,
            @Pattern(regexp = SalesOrderRules.QTY_PATTERN, message = SalesOrderRules.FREE_MESSAGE)
            @Schema(description = "Free quantity of a scheme, decimal text; leave out for none") String freeQty,
            @NotNull @Pattern(regexp = SalesOrderRules.RATE_PATTERN, message = SalesOrderRules.RATE_MESSAGE)
            @Schema(description = "Agreed rate before GST, decimal text, e.g. \"98.5\"") String rate,
            @Pattern(regexp = SalesOrderRules.DISCOUNT_PATTERN, message = SalesOrderRules.DISCOUNT_MESSAGE)
            @Schema(description = "Line discount %, decimal text; leave out for none") String discountPct) {
    }

    @Schema(name = "SalesOrderCancelRequest")
    record CancelRequest(@NotNull @Size(max = SalesOrderRules.REASON_MAX) String reason) {
    }
}
