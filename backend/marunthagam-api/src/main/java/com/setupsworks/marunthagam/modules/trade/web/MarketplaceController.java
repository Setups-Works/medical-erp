package com.setupsworks.marunthagam.modules.trade.web;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.setupsworks.marunthagam.modules.trade.service.MarketplaceService;
import com.setupsworks.marunthagam.modules.trade.service.MarketplaceService.Items;
import com.setupsworks.marunthagam.modules.trade.service.MarketplaceService.PlacedOrders;
import com.setupsworks.marunthagam.modules.trade.service.TradeOrderService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Compare distributors and order from several at once (PUR-18, /purchase/marketplace). Permission in the service. */
@RestController
@RequestMapping(path = "/api/v1/marketplace", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Distributor marketplace", description = "Rates, schemes and stock across distributors. Needs purchase.order.manage.")
class MarketplaceController {

    private static final String DECIMAL = "^\\d{1,14}(\\.\\d{1,4})?$";

    @Schema(name = "MarketplaceAskLine", description = "offerKeys: the offers to price, as the search returned them")
    record AskLine(@NotNull UUID itemId, @NotBlank @Size(max = 10) String qty,
            @NotEmpty @Size(max = 100) List<@NotBlank @Size(max = 100) String> offerKeys) {
    }

    @Schema(name = "MarketplaceCompareRequest")
    record CompareRequest(@NotEmpty List<@Valid @NotNull AskLine> lines) {
    }

    @Schema(name = "MarketplaceOrderLineRequest", description = "amount and freeQty as shown for the chosen offer")
    record OrderLine(@NotNull UUID itemId, @NotBlank @Size(max = 10) String qty, @NotBlank @Size(max = 100) String offerKey,
            @NotNull @Pattern(regexp = DECIMAL) String amount, @NotNull @Pattern(regexp = DECIMAL) String freeQty) {
    }

    @Schema(name = "MarketplaceOrderRequest")
    record OrderRequest(UUID branchId, LocalDate expectedDate, @Size(max = TradeOrderService.NOTES_MAX) String notes,
            @NotEmpty List<@Valid @NotNull OrderLine> lines) {
    }

    private final MarketplaceService service;

    MarketplaceController(MarketplaceService service) {
        this.service = service;
    }

    @Operation(operationId = "searchMarketplace", summary = "Who sells a medicine, and at what rate, scheme and stock", description = "Distributors linked on Marunthagam live, the others from their price list or rate contract. Cheapest first.")
    @GetMapping("/items")
    Items search(@RequestParam @Size(max = 100) String q) {
        return service.search(q);
    }

    @Operation(operationId = "compareMarketplace", summary = "Price a basket at every distributor", description = "Nothing is saved. Best first: enough stock, then the lowest cost per pack with free goods counted.")
    @PostMapping(path = "/compare", consumes = MediaType.APPLICATION_JSON_VALUE)
    Items compare(@Valid @RequestBody CompareRequest r) {
        return service.compare(r.lines().stream().map(l -> new MarketplaceService.AskLine(l.itemId(), l.qty(), l.offerKeys())).toList());
    }

    @Operation(operationId = "placeMarketplaceOrders", summary = "Order a basket, one purchase order per distributor", description = "Needs an Idempotency-Key; repeating it returns the orders already made and tries the failed ones again. "
            + "409 TRADE_RATE_CHANGED when any amount or free quantity differs from the one sent: then nothing new is ordered.")
    @PostMapping(path = "/orders", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    PlacedOrders place(@Valid @RequestBody OrderRequest r, @RequestHeader(name = "Idempotency-Key", required = false) UUID key) {
        return service.place(new MarketplaceService.NewOrders(r.branchId(), r.expectedDate(), r.notes(), r.lines().stream()
                .map(l -> new MarketplaceService.OrderLine(l.itemId(), l.qty(), l.offerKey(), l.amount(), l.freeQty())).toList()), key);
    }
}
