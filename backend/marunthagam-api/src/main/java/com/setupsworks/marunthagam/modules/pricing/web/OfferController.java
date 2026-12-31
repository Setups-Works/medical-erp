package com.setupsworks.marunthagam.modules.pricing.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.pricing.dto.request.OfferRequest;
import com.setupsworks.marunthagam.modules.pricing.dto.response.OfferOptionsResponse;
import com.setupsworks.marunthagam.modules.pricing.dto.response.OfferPageResponse;
import com.setupsworks.marunthagam.modules.pricing.dto.response.OfferResponse;
import com.setupsworks.marunthagam.modules.pricing.dto.response.OfferUsageResponse;
import com.setupsworks.marunthagam.modules.pricing.service.OfferService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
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

/** Offers and coupons (CRM-05, PRC-15) for /crm/offers. Permissions are checked here. */
@RestController
@Validated
@RequestMapping(path = "/api/v1/offers", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Offers", description = "Offers and coupons the counter applies to a bill.")
class OfferController {

    private static final String VIEW = "pricing.offer.view";
    private static final String MANAGE = "pricing.offer.manage";

    private final OfferService service;

    OfferController(OfferService service) {
        this.service = service;
    }

    @Operation(operationId = "listOffers", summary = "Offers and coupons, in the order the counter applies them", description = "Needs pricing.offer.view. state OFF, UPCOMING, CURRENT, ENDED or ALL. flash: only flash sales; without it they are left out.")
    @ApiResponse(responseCode = "200", description = "OK")
    @GetMapping
    @RequiresPermission(VIEW)
    OfferPageResponse list(@RequestParam(required = false) @Size(max = 100) String q, @RequestParam(required = false) String state, @RequestParam(required = false) Boolean coupon, @RequestParam(defaultValue = "false") boolean flash,
            @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.list(q, state, coupon, flash, page, size);
    }

    @Operation(operationId = "getOfferOptions", summary = "Branches, customer segments and categories an offer can be for")
    @ApiResponse(responseCode = "200", description = "OK")
    @GetMapping("/options")
    @RequiresPermission(VIEW)
    OfferOptionsResponse options() {
        return service.options();
    }

    @Operation(operationId = "getOfferUsage", summary = "What offers gave between two days, at the branches the person works at", description = "Needs pricing.offer.view. Without dates: this month.")
    @ApiResponse(responseCode = "200", description = "OK")
    @ApiResponse(responseCode = "400", description = "PRICING_DATES_INVALID")
    @GetMapping("/usage")
    @RequiresPermission(VIEW)
    OfferUsageResponse usage(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return service.usage(from, to);
    }

    @Operation(operationId = "getOffer", summary = "One offer")
    @ApiResponse(responseCode = "200", description = "OK")
    @ApiResponse(responseCode = "404", description = "PRICING_OFFER_NOT_FOUND")
    @GetMapping("/{id}")
    @RequiresPermission(VIEW)
    ResponseEntity<OfferResponse> get(@PathVariable UUID id) {
        OfferResponse v = service.get(id);
        return ResponseEntity.ok().eTag("\"" + v.version() + "\"").body(v);
    }

    @Operation(operationId = "addOffer", summary = "Add an offer", description = "Needs pricing.offer.manage. The same id again returns the offer already made.")
    @ApiResponse(responseCode = "201", description = "Added")
    @ApiResponse(responseCode = "400", description = "PRICING_OFFER_*_INVALID, PRICING_DATES_INVALID")
    @ApiResponse(responseCode = "403", description = "PRICING_OFFER_BRANCH_DENIED")
    @ApiResponse(responseCode = "404", description = "PRICING_OFFER_TARGET_NOT_FOUND, PRICING_OFFER_SEGMENT_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "PRICING_OFFER_CODE_TAKEN")
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @RequiresPermission(MANAGE)
    ResponseEntity<OfferResponse> add(@Valid @RequestBody OfferRequest body) {
        OfferResponse v = service.add(body);
        return ResponseEntity.status(HttpStatus.CREATED).eTag("\"" + v.version() + "\"").body(v);
    }

    @Operation(operationId = "updateOffer", summary = "Change an offer or switch it off", description = "Needs pricing.offer.manage; If-Match carries the version. The kind can't change. Posted bills keep what they gave.")
    @ApiResponse(responseCode = "200", description = "OK")
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, PRICING_OFFER_CODE_TAKEN")
    @PutMapping(path = "/{id}", consumes = MediaType.APPLICATION_JSON_VALUE)
    @RequiresPermission(MANAGE)
    ResponseEntity<OfferResponse> update(@PathVariable UUID id, @Valid @RequestBody OfferRequest body, @RequestHeader(name = "If-Match", required = false) String ifMatch) {
        OfferResponse v = service.change(id, body, Versions.fromIfMatch(ifMatch));
        return ResponseEntity.ok().eTag("\"" + v.version() + "\"").body(v);
    }
}
