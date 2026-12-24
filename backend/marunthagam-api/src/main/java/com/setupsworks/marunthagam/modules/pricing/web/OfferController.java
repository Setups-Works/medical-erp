package com.setupsworks.marunthagam.modules.pricing.web;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.pricing.service.OfferService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Offers and coupons (CRM-05, PRC-15) for /crm/offers. Permissions are checked in the service. */
@RestController
@Validated
@RequestMapping(path = "/api/v1/offers", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Offers", description = "Offers and coupons the counter applies to a bill.")
class OfferController {

    private static final String MONEY = "^$|^\\d{1,9}(\\.\\d{1,2})?$";
    private static final String MONEY_TEXT = "Enter a number above 0, with up to 2 decimals.";

    @Schema(name = "OfferTargetRequest")
    record TargetRequest(@NotNull @Pattern(regexp = "ITEM|CATEGORY|MANUFACTURER") String type, @NotNull UUID id, @Min(1) @Max(999) Integer qty, Boolean reward,
            @Pattern(regexp = MONEY, message = MONEY_TEXT) String price) {
    }

    @Schema(name = "OfferRequest", description = "kind BILL, ITEM, BUY_GET, COMBO or FLASH; benefit PERCENT or AMOUNT (per pack for ITEM, per set for COMBO). weekdays: 1 Monday to 7 Sunday, none sent = every day. "
            + "A FLASH sale runs without a break from validFrom fromTime to validTo toTime and has a price a pack for each medicine; it is worked out before other offers. Fields that don't belong to the kind are ignored.")
    record OfferRequest(UUID id, @NotBlank @Size(max = 100) String name, @NotBlank @Size(max = 10) String kind, UUID branchId, @NotNull @Min(1) @Max(999) Integer priority, boolean combinable,
            @Size(max = 10) String benefit, @Pattern(regexp = MONEY, message = MONEY_TEXT) String value, @Pattern(regexp = MONEY, message = MONEY_TEXT) String maxDiscount,
            @Pattern(regexp = MONEY, message = MONEY_TEXT) String minBill, @Min(1) @Max(9999) Integer minQty, @Min(1) @Max(999) Integer buyQty, @Min(1) @Max(999) Integer getQty,
            @Min(1) @Max(730) Integer nearExpiryDays, LocalDate validFrom, LocalDate validTo, @Size(max = 7) List<@Min(1) @Max(7) Integer> weekdays,
            @Pattern(regexp = "^$|^([01]\\d|2[0-3]):[0-5]\\d$", message = "Enter a time like 14:30.") String fromTime,
            @Pattern(regexp = "^$|^([01]\\d|2[0-3]):[0-5]\\d$", message = "Enter a time like 14:30.") String toTime, UUID segmentId, @Min(1) @Max(3650) Integer spendDays,
            @Pattern(regexp = MONEY, message = MONEY_TEXT) String spendMin, @Pattern(regexp = "^$|^[A-Za-z0-9-]{3,20}$", message = "Use 3 to 20 letters, digits or hyphens.") String couponCode,
            @Min(1) @Max(1_000_000) Integer maxUses, @Min(1) @Max(1000) Integer maxUsesPerCustomer, @Size(max = 200) List<@Valid TargetRequest> targets, boolean active) {

        OfferService.Save toSave() {
            return new OfferService.Save(id, name, kind, branchId, priority, combinable, benefit, value, maxDiscount, minBill, minQty, buyQty, getQty, nearExpiryDays, validFrom, validTo, weekdays,
                    fromTime, toTime, segmentId, spendDays, spendMin, couponCode, maxUses, maxUsesPerCustomer,
                    targets == null ? List.of() : targets.stream().map(t -> new OfferService.NewTarget(t.type(), t.id(), t.qty(), Boolean.TRUE.equals(t.reward()), t.price())).toList(), active);
        }
    }

    private final OfferService service;

    OfferController(OfferService service) {
        this.service = service;
    }

    @Operation(operationId = "listOffers", summary = "Offers and coupons, in the order the counter applies them", description = "Needs pricing.offer.view. state OFF, UPCOMING, CURRENT, ENDED or ALL. flash: only flash sales; without it they are left out.")
    @ApiResponse(responseCode = "200", description = "OK")
    @GetMapping
    OfferService.Page list(@RequestParam(required = false) @Size(max = 100) String q, @RequestParam(required = false) String state, @RequestParam(required = false) Boolean coupon, @RequestParam(defaultValue = "false") boolean flash,
            @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(q, state, coupon, flash, page, size);
    }

    @Operation(operationId = "getOfferOptions", summary = "Branches, customer segments and categories an offer can be for")
    @ApiResponse(responseCode = "200", description = "OK")
    @GetMapping("/options")
    OfferService.Options options() {
        return service.options();
    }

    @Operation(operationId = "getOfferUsage", summary = "What offers gave between two days, at the branches the person works at", description = "Needs pricing.offer.view. Without dates: this month.")
    @ApiResponse(responseCode = "200", description = "OK")
    @ApiResponse(responseCode = "400", description = "PRICING_DATES_INVALID")
    @GetMapping("/usage")
    OfferService.Usage usage(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return service.usage(from, to);
    }

    @Operation(operationId = "getOffer", summary = "One offer")
    @ApiResponse(responseCode = "200", description = "OK")
    @ApiResponse(responseCode = "404", description = "PRICING_OFFER_NOT_FOUND")
    @GetMapping("/{id}")
    ResponseEntity<OfferService.View> get(@PathVariable UUID id) {
        OfferService.View v = service.get(id);
        return ResponseEntity.ok().eTag("\"" + v.version() + "\"").body(v);
    }

    @Operation(operationId = "addOffer", summary = "Add an offer", description = "Needs pricing.offer.manage. The same id again returns the offer already made.")
    @ApiResponse(responseCode = "201", description = "Added")
    @ApiResponse(responseCode = "400", description = "PRICING_OFFER_*_INVALID, PRICING_DATES_INVALID")
    @ApiResponse(responseCode = "403", description = "PRICING_OFFER_BRANCH_DENIED")
    @ApiResponse(responseCode = "404", description = "PRICING_OFFER_TARGET_NOT_FOUND, PRICING_OFFER_SEGMENT_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "PRICING_OFFER_CODE_TAKEN")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<OfferService.View> add(@Valid @RequestBody OfferRequest body) {
        OfferService.View v = service.add(body.toSave());
        return ResponseEntity.status(HttpStatus.CREATED).eTag("\"" + v.version() + "\"").body(v);
    }

    @Operation(operationId = "updateOffer", summary = "Change an offer or switch it off", description = "Needs pricing.offer.manage; If-Match carries the version. The kind can't change. Posted bills keep what they gave.")
    @ApiResponse(responseCode = "200", description = "OK")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, PRICING_OFFER_CODE_TAKEN")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<OfferService.View> update(@PathVariable UUID id, @Valid @RequestBody OfferRequest body, @RequestHeader(name = "If-Match", required = false) String ifMatch) {
        OfferService.View v = service.change(id, body.toSave(), ifMatch);
        return ResponseEntity.ok().eTag("\"" + v.version() + "\"").body(v);
    }
}
