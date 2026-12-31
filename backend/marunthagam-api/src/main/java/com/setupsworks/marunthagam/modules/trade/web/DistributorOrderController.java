package com.setupsworks.marunthagam.modules.trade.web;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.setupsworks.marunthagam.modules.trade.service.TradeCatalogueService;
import com.setupsworks.marunthagam.modules.trade.service.TradeCatalogueService.Catalogue;
import com.setupsworks.marunthagam.modules.trade.service.TradeCatalogueService.CatalogueItem;
import com.setupsworks.marunthagam.modules.trade.service.TradeOrderService;
import com.setupsworks.marunthagam.modules.trade.service.TradeOrderService.Detail;
import com.setupsworks.marunthagam.modules.trade.service.TradeOrderService.QuoteView;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Orders to a linked distributor (MKT-03, /wholesale/distributor-orders). Permissions are checked in the services. */
@RestController
@RequestMapping(path = "/api/v1/distributor-orders", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Online ordering")
class DistributorOrderController {

    private final TradeCatalogueService catalogue;
    private final TradeOrderService orders;

    DistributorOrderController(TradeCatalogueService catalogue, TradeOrderService orders) {
        this.catalogue = catalogue;
        this.orders = orders;
    }

    @Schema(name = "TradeMatchRequest", description = "itemId: your own medicine; leave it out to add the distributor's as a new one (also needs catalog.item.manage)")
    record MatchRequest(@NotNull UUID distributorItemId, UUID itemId) {
    }

    @Schema(name = "TradeOrderLineRequest")
    record LineRequest(@NotNull UUID distributorItemId, @NotBlank @Size(max = 10) String qty) {
    }

    @Schema(name = "TradeQuoteRequest")
    record QuoteRequest(@NotEmpty List<@Valid @NotNull LineRequest> lines) {
    }

    @Schema(name = "TradeOrderRequest")
    record OrderRequest(@NotNull UUID connectionId, UUID branchId, LocalDate expectedDate,
            @Size(max = TradeOrderService.NOTES_MAX) String notes, @NotBlank @Size(max = 64) String quoteRef,
            @NotEmpty List<@Valid @NotNull LineRequest> lines) {
    }

    @Schema(name = "TradeWithdrawRequest")
    record WithdrawRequest(@NotBlank @Size(max = TradeOrderService.REASON_MAX) String reason) {
    }

    @Operation(operationId = "searchDistributorItems", summary = "Search a linked distributor's medicines", description = "This retailer's live rate, best discount, free goods and stock, and the own medicine each one is. Needs purchase.order.manage.")
    @GetMapping("/connections/{connectionId}/items")
    Catalogue search(@PathVariable UUID connectionId, @RequestParam @Size(max = 100) String q) {
        return catalogue.search(connectionId, q);
    }

    @Operation(operationId = "matchDistributorItem", summary = "Say which own medicine a distributor's medicine is, or add it")
    @PostMapping(path = "/connections/{connectionId}/matches", consumes = MediaType.APPLICATION_JSON_VALUE)
    CatalogueItem match(@PathVariable UUID connectionId, @Valid @RequestBody MatchRequest r) {
        return catalogue.match(connectionId, r.distributorItemId(), r.itemId());
    }

    @Operation(operationId = "quoteDistributorOrder", summary = "Price an order now", description = "Nothing is saved. Send the quoteRef with the order.")
    @PostMapping(path = "/connections/{connectionId}/quote", consumes = MediaType.APPLICATION_JSON_VALUE)
    QuoteView quote(@PathVariable UUID connectionId, @Valid @RequestBody QuoteRequest r) {
        return orders.quote(connectionId, lines(r.lines()));
    }

    @Operation(operationId = "listDistributorOrders", summary = "Orders sent to distributors, newest first", description = "Needs purchase.order.view.")
    @GetMapping
    TradeOrderService.Page list(@RequestParam(required = false) @Size(max = 20) String status,
            @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "25") @Min(1) @Max(200) int size) {
        return orders.list(status, page, size);
    }

    @Operation(operationId = "getDistributorOrder", summary = "One order with its lines")
    @GetMapping("/{id}")
    Detail get(@PathVariable UUID id) {
        return orders.get(id);
    }

    @Operation(operationId = "placeDistributorOrder", summary = "Order from a linked distributor", description = "Makes and issues a purchase order here and a draft sales order there. "
            + "Needs purchase.order.manage and an Idempotency-Key; repeating the key returns the first order. status WAITING means it is saved here but not at the distributor yet (waitingFor says why). "
            + "409 TRADE_RATE_CHANGED when anything differs from the quote.")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    Detail place(@Valid @RequestBody OrderRequest r, @RequestHeader(name = "Idempotency-Key", required = false) UUID key) {
        return orders.place(new TradeOrderService.NewOrder(r.connectionId(), r.branchId(), r.expectedDate(), r.notes(),
                r.quoteRef(), lines(r.lines())), key);
    }

    @Operation(operationId = "sendDistributorOrder", summary = "Send a waiting order again")
    @PostMapping("/{id}/send")
    Detail send(@PathVariable UUID id) {
        return orders.send(id);
    }

    @Operation(operationId = "withdrawDistributorOrder", summary = "Take an order back and cancel its purchase order", description = "Until the distributor confirms it (409 TRADE_ORDER_ACCEPTED). For a refused order it cancels the purchase order.")
    @PostMapping(path = "/{id}/withdraw", consumes = MediaType.APPLICATION_JSON_VALUE)
    Detail withdraw(@PathVariable UUID id, @Valid @RequestBody WithdrawRequest r) {
        return orders.withdraw(id, r.reason());
    }

    private static List<TradeOrderService.NewLine> lines(List<LineRequest> lines) {
        return lines.stream().map(l -> new TradeOrderService.NewLine(l.distributorItemId(), l.qty())).toList();
    }
}
