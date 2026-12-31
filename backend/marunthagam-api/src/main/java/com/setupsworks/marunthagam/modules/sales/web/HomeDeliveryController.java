package com.setupsworks.marunthagam.modules.sales.web;

import java.math.BigDecimal;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.dto.request.DeliveryOrderRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.DeliveryRiderRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.DeliveryRiderStateRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.DeliverySettlementRequest;
import com.setupsworks.marunthagam.modules.sales.dto.request.DeliveryStatusRequest;
import com.setupsworks.marunthagam.modules.sales.dto.response.DeliveryBoardResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.DeliveryLinkResponse;
import com.setupsworks.marunthagam.modules.sales.dto.response.DeliveryQuoteResponse;
import com.setupsworks.marunthagam.modules.sales.service.DeliveryTrackingService;
import com.setupsworks.marunthagam.modules.sales.service.HomeDeliveryService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Home delivery")
@RestController
@RequestMapping(path = "/api/v1/sales/delivery", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("sales.delivery.view")
class HomeDeliveryController {

    private static final String MONEY = "[0-9]{1,13}(\\.[0-9]{1,2})?";

    private final HomeDeliveryService service;
    private final DeliveryTrackingService tracking;

    HomeDeliveryController(HomeDeliveryService service, DeliveryTrackingService tracking) {
        this.service = service;
        this.tracking = tracking;
    }

    @GetMapping
    DeliveryBoardResponse getDeliveryBoard(@RequestParam(required = false) UUID branchId) {
        return service.board(branchId);
    }

    @GetMapping("/quote")
    DeliveryQuoteResponse getDeliveryQuote(@RequestParam UUID branchId,
            @RequestParam @Pattern(regexp = "[1-9][0-9]{5}", message = "Enter a 6-digit PIN code.") String pincode,
            @RequestParam(required = false) @Pattern(regexp = MONEY, message = "Enter an amount.") String amount) {
        return service.quote(branchId, pincode, amount == null ? null : new BigDecimal(amount));
    }

    @RequiresPermission("sales.delivery.manage")
    @PostMapping(path = "/riders", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    void addDeliveryRider(@Valid @RequestBody DeliveryRiderRequest r) {
        service.addRider(r);
    }

    @RequiresPermission("sales.delivery.manage")
    @PutMapping(path = "/riders/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void setDeliveryRiderActive(@PathVariable UUID id, @Valid @RequestBody DeliveryRiderStateRequest r) {
        service.setRiderActive(id, r);
    }

    @RequiresPermission("sales.delivery.manage")
    @PostMapping(path = "/orders", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    void createDeliveryOrder(@Valid @RequestBody DeliveryOrderRequest r) {
        service.create(r);
    }

    @RequiresPermission("sales.delivery.manage")
    @PostMapping(path = "/orders/{id}/status", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void moveDeliveryOrder(@PathVariable UUID id, @Valid @RequestBody DeliveryStatusRequest r) {
        service.move(id, r);
    }

    /** DLV-02: a private link for the customer. Earlier links of the order keep working. */
    @RequiresPermission("sales.delivery.manage")
    @PostMapping("/orders/{id}/tracking-link")
    @ResponseStatus(HttpStatus.CREATED)
    DeliveryLinkResponse createDeliveryTrackingLink(@PathVariable UUID id) {
        return tracking.customerLink(id);
    }

    /** DLV-02: the link a rider shares their position from. The rider's earlier link stops working. */
    @RequiresPermission("sales.delivery.manage")
    @PostMapping("/riders/{id}/location-link")
    @ResponseStatus(HttpStatus.CREATED)
    DeliveryLinkResponse createRiderLocationLink(@PathVariable UUID id) {
        return tracking.riderLink(id);
    }

    @RequiresPermission("sales.delivery.settle")
    @PostMapping(path = "/settlements", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    void settleDeliveryCash(@RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody DeliverySettlementRequest r) {
        service.settle(r, idempotencyKey);
    }
}
