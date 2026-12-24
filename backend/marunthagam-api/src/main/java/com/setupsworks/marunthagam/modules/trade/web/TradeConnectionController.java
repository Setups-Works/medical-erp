package com.setupsworks.marunthagam.modules.trade.web;

import java.util.UUID;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.setupsworks.marunthagam.modules.trade.service.TradeConnectionService;
import com.setupsworks.marunthagam.modules.trade.service.TradeConnectionService.Connections;
import com.setupsworks.marunthagam.modules.trade.service.TradeConnectionService.Distributor;
import com.setupsworks.marunthagam.modules.trade.service.TradeConnectionService.Invite;
import com.setupsworks.marunthagam.modules.trade.service.TradeConnectionService.Retailer;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Links between a distributor and a retailer (MKT-03). Permissions are checked in the service. */
@RestController
@RequestMapping(path = "/api/v1/trade-connections", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Online ordering", description = "A retailer on Marunthagam orders from a distributor on Marunthagam. Each sees only its own side of the link.")
class TradeConnectionController {

    private final TradeConnectionService service;

    TradeConnectionController(TradeConnectionService service) {
        this.service = service;
    }

    @Schema(name = "TradeInviteRequest")
    record InviteRequest(@NotNull UUID customerId, @NotNull UUID branchId, @NotNull Boolean showStockQty) {
    }

    @Schema(name = "TradeJoinRequest")
    record JoinRequest(@NotBlank @Size(max = 30) String code, @NotNull UUID supplierId) {
    }

    @Schema(name = "TradeStockViewRequest")
    record StockViewRequest(@NotNull Boolean showStockQty) {
    }

    @Operation(operationId = "listTradeConnections", summary = "Linked distributors and retailers", description = "Needs purchase.order.view; the retailers side also needs trade.connection.manage.")
    @GetMapping
    Connections list() {
        return service.list();
    }

    @Operation(operationId = "inviteRetailer", summary = "Make a one-time code for a customer", description = "Needs trade.connection.manage. 409 TRADE_CUSTOMER_LINKED when the customer already has an open code or a link.")
    @PostMapping(path = "/invites", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    Invite invite(@Valid @RequestBody InviteRequest r) {
        return service.invite(r.customerId(), r.branchId(), r.showStockQty());
    }

    @Operation(operationId = "joinDistributor", summary = "Enter a distributor's code", description = "Needs trade.connection.manage. 422 TRADE_CODE_INVALID, TRADE_OWN_CODE; 409 TRADE_ALREADY_LINKED.")
    @PostMapping(path = "/join", consumes = MediaType.APPLICATION_JSON_VALUE)
    Distributor join(@Valid @RequestBody JoinRequest r) {
        return service.join(r.code(), r.supplierId());
    }

    @Operation(operationId = "setTradeStockView", summary = "Show a retailer the quantity in stock, or only whether there is any", description = "The distributor's side only. If-Match = the version.")
    @PutMapping(path = "/{id}/stock-view", consumes = MediaType.APPLICATION_JSON_VALUE)
    Retailer stockView(@PathVariable UUID id, @Valid @RequestBody StockViewRequest r,
            @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        return service.showStock(id, r.showStockQty(), ifMatch);
    }

    @Operation(operationId = "endTradeConnection", summary = "End a link or cancel a code", description = "Either side. If-Match = the version. Orders already sent stay with the distributor.")
    @PostMapping("/{id}/end")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void end(@PathVariable UUID id, @RequestHeader(name = HttpHeaders.IF_MATCH, required = false) String ifMatch) {
        service.end(id, ifMatch);
    }
}
