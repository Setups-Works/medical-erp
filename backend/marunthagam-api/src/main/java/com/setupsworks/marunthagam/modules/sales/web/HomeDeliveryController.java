package com.setupsworks.marunthagam.modules.sales.web;

import java.math.BigDecimal;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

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

import com.setupsworks.marunthagam.modules.sales.service.DeliveryTrackingService;
import com.setupsworks.marunthagam.modules.sales.service.HomeDeliveryService;

import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "Home delivery")
@RestController
@RequestMapping(path = "/api/v1/sales/delivery", produces = MediaType.APPLICATION_JSON_VALUE)
class HomeDeliveryController {

    private static final String PHONE = "[6-9][0-9]{9}";
    private static final String MONEY = "[0-9]{1,13}(\\.[0-9]{1,2})?";

    @Schema(name = "DeliveryRiderRequest")
    record RiderRequest(@NotNull UUID branchId, @NotBlank(message = "Enter the name.") @Size(max = 100) String name,
            @NotNull @Pattern(regexp = PHONE, message = "Enter a 10-digit mobile number.") String phone) {
    }

    @Schema(name = "DeliveryRiderState")
    record RiderState(boolean active) {
    }

    @Schema(name = "DeliveryOrderRequest")
    record OrderRequest(@NotNull UUID branchId, @Size(max = 40) String billNo,
            @NotBlank(message = "Enter the name.") @Size(max = 200) String customerName,
            @NotNull @Pattern(regexp = PHONE, message = "Enter a 10-digit mobile number.") String phone,
            @NotBlank(message = "Enter the address.") @Size(max = 500) String address,
            @Pattern(regexp = MONEY, message = "Enter an amount.") String amount, boolean cashOnDelivery,
            @Size(max = 300) String note,
            @Pattern(regexp = "|[1-9][0-9]{5}", message = "Enter a 6-digit PIN code.") String pincode) {
    }

    @Schema(name = "DeliveryStatusRequest")
    record StatusRequest(@NotBlank String status, UUID riderId) {
    }

    @Schema(name = "DeliverySettlementRequest")
    record SettlementRequest(@NotNull UUID riderId, @NotNull @Pattern(regexp = "[0-9]{1,13}(\\.[0-9]{1,4})?") String amount) {
    }

    private final HomeDeliveryService service;
    private final DeliveryTrackingService tracking;

    HomeDeliveryController(HomeDeliveryService service, DeliveryTrackingService tracking) {
        this.service = service;
        this.tracking = tracking;
    }

    @GetMapping
    HomeDeliveryService.Board getDeliveryBoard(@RequestParam(required = false) UUID branchId) {
        return service.board(branchId);
    }

    @GetMapping("/quote")
    HomeDeliveryService.Quote getDeliveryQuote(@RequestParam UUID branchId,
            @RequestParam @Pattern(regexp = "[1-9][0-9]{5}", message = "Enter a 6-digit PIN code.") String pincode,
            @RequestParam(required = false) @Pattern(regexp = MONEY, message = "Enter an amount.") String amount) {
        return service.quote(branchId, pincode, amount == null ? null : new BigDecimal(amount));
    }

    @PostMapping(path = "/riders", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    void addDeliveryRider(@Valid @RequestBody RiderRequest r) {
        service.addRider(r.branchId(), r.name(), r.phone());
    }

    @PutMapping(path = "/riders/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void setDeliveryRiderActive(@PathVariable UUID id, @Valid @RequestBody RiderState r) {
        service.setRiderActive(id, r.active());
    }

    @PostMapping(path = "/orders", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    void createDeliveryOrder(@Valid @RequestBody OrderRequest r) {
        service.create(new HomeDeliveryService.NewOrder(r.branchId(), r.billNo(), r.customerName(), r.phone(),
                r.address(), r.amount() == null ? null : new BigDecimal(r.amount()), r.cashOnDelivery(), r.note(),
                r.pincode()));
    }

    @PostMapping(path = "/orders/{id}/status", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void moveDeliveryOrder(@PathVariable UUID id, @Valid @RequestBody StatusRequest r) {
        service.move(id, r.status(), r.riderId());
    }

    /** DLV-02: a private link for the customer. Earlier links of the order keep working. */
    @PostMapping("/orders/{id}/tracking-link")
    @ResponseStatus(HttpStatus.CREATED)
    DeliveryTrackingService.Link createDeliveryTrackingLink(@PathVariable UUID id) {
        return tracking.customerLink(id);
    }

    /** DLV-02: the link a rider shares their position from. The rider's earlier link stops working. */
    @PostMapping("/riders/{id}/location-link")
    @ResponseStatus(HttpStatus.CREATED)
    DeliveryTrackingService.Link createRiderLocationLink(@PathVariable UUID id) {
        return tracking.riderLink(id);
    }

    @PostMapping(path = "/settlements", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    void settleDeliveryCash(@RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @Valid @RequestBody SettlementRequest r) {
        service.settle(r.riderId(), new BigDecimal(r.amount()), idempotencyKey);
    }
}
