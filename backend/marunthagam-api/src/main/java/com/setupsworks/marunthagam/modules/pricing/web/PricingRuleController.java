package com.setupsworks.marunthagam.modules.pricing.web;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.pricing.service.PricingRuleService;
import com.setupsworks.marunthagam.modules.pricing.service.PricingRuleService.DiscountPage;
import com.setupsworks.marunthagam.modules.pricing.service.PricingRuleService.DiscountView;
import com.setupsworks.marunthagam.modules.pricing.service.PricingRuleService.NewDiscount;
import com.setupsworks.marunthagam.modules.pricing.service.PricingRuleService.NewRule;
import com.setupsworks.marunthagam.modules.pricing.service.PricingRuleService.RulePage;
import com.setupsworks.marunthagam.modules.pricing.service.PricingRuleService.RuleView;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

import org.springframework.format.annotation.DateTimeFormat;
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

/** Margin price rules (PRC-03) and company-wise discounts (PRC-11) for /wholesale/pricing. Permissions are checked in the service. */
@RestController
@RequestMapping(path = "/api/v1", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Distributor pricing", description = "Margin price rules and company-wise discounts.")
class PricingRuleController {

    @Schema(name = "PriceRuleCreateRequest")
    record RuleRequest(UUID priceListId, @Size(max = 14) String scopeType, UUID scopeId, @Size(max = 14) String kind, @Size(max = 12) String pct) {
    }

    @Schema(name = "PriceRuleUpdateRequest")
    record RuleUpdate(@Size(max = 14) String kind, @Size(max = 12) String pct, boolean active) {
    }

    @Schema(name = "CompanyDiscountCreateRequest")
    record DiscountRequest(UUID manufacturerId, UUID priceListId, @Size(max = 8) String discountPct, @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate validFrom,
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate validTo) {
    }

    @Schema(name = "CompanyDiscountUpdateRequest")
    record DiscountUpdate(@Size(max = 8) String discountPct, @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate validFrom, @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate validTo, boolean active) {
    }

    private final PricingRuleService service;

    PricingRuleController(PricingRuleService service) {
        this.service = service;
    }

    @Operation(operationId = "listPriceRules", summary = "Margin price rules, by price list",
            description = "Needs pricing.rule.view. status ACTIVE | INACTIVE | ALL (default). A rule works out the rate of a medicine on a price list when the list has no explicit rate: MRP less a percent (PTR = MRP - 20%) or cost plus a percent, never above the MRP. "
                    + "Scope ALL, MANUFACTURER or ITEM; the most specific rule wins, an explicit list rate always wins.")
    @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = RulePage.class)))
    @GetMapping("/price-rules")
    RulePage rules(@RequestParam(required = false) UUID priceListId, @RequestParam(required = false) String status, @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.rules(priceListId, status, page, size);
    }

    @Operation(operationId = "addPriceRule", summary = "Add a margin price rule", description = "Needs pricing.rule.manage. One active rule per price list and scope (409 PRICING_RULE_DUPLICATE).")
    @ApiResponse(responseCode = "201", description = "Added", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = RuleView.class)))
    @ApiResponse(responseCode = "400", description = "PRICING_RULE_SCOPE_INVALID, PRICING_RULE_KIND_INVALID, PRICING_RULE_PCT_INVALID")
    @ApiResponse(responseCode = "404", description = "PRICING_PRICE_LIST_NOT_FOUND, PRICING_MANUFACTURER_NOT_FOUND, PRICING_ITEM_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "PRICING_RULE_DUPLICATE")
    @PostMapping("/price-rules")
    ResponseEntity<RuleView> addRule(@RequestBody RuleRequest r) {
        RuleView v = service.addRule(new NewRule(r.priceListId(), r.scopeType(), r.scopeId(), r.kind(), r.pct()));
        return ResponseEntity.status(HttpStatus.CREATED).eTag("\"" + v.version() + "\"").body(v);
    }

    @Operation(operationId = "updatePriceRule", summary = "Change a margin price rule or switch it off", description = "Needs pricing.rule.manage; If-Match carries the version. The price list and scope can't change.")
    @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = RuleView.class)))
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, PRICING_RULE_DUPLICATE")
    @PutMapping("/price-rules/{id}")
    ResponseEntity<RuleView> updateRule(@PathVariable UUID id, @RequestBody RuleUpdate r, @RequestHeader(name = "If-Match", required = false) String ifMatch) {
        RuleView v = service.updateRule(id, r.kind(), r.pct(), r.active(), ifMatch);
        return ResponseEntity.ok().eTag("\"" + v.version() + "\"").body(v);
    }

    @Operation(operationId = "listCompanyDiscounts", summary = "Company-wise (manufacturer-wise) discounts",
            description = "Needs pricing.rule.view. A discount percent for a manufacturer's medicines, for everyone (no price list) or for the customers on one price list, between dates. status ACTIVE | INACTIVE | ALL (default).")
    @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = DiscountPage.class)))
    @GetMapping("/company-discounts")
    DiscountPage discounts(@RequestParam(required = false) String status, @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.discounts(status, page, size);
    }

    @Operation(operationId = "addCompanyDiscount", summary = "Add a company-wise discount", description = "Needs pricing.rule.manage. Two active discounts of one manufacturer and price list may not overlap in dates (409 PRICING_COMPANY_DISCOUNT_OVERLAP). validFrom defaults to today.")
    @ApiResponse(responseCode = "201", description = "Added", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = DiscountView.class)))
    @ApiResponse(responseCode = "400", description = "PRICING_DISCOUNT_INVALID, PRICING_DATES_INVALID")
    @ApiResponse(responseCode = "404", description = "PRICING_MANUFACTURER_NOT_FOUND, PRICING_PRICE_LIST_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "PRICING_COMPANY_DISCOUNT_OVERLAP")
    @PostMapping("/company-discounts")
    ResponseEntity<DiscountView> addDiscount(@RequestBody DiscountRequest r) {
        DiscountView v = service.addDiscount(new NewDiscount(r.manufacturerId(), r.priceListId(), r.discountPct(), r.validFrom(), r.validTo()));
        return ResponseEntity.status(HttpStatus.CREATED).eTag("\"" + v.version() + "\"").body(v);
    }

    @Operation(operationId = "updateCompanyDiscount", summary = "Change a company-wise discount or switch it off", description = "Needs pricing.rule.manage; If-Match carries the version. The manufacturer and price list can't change.")
    @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = DiscountView.class)))
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, PRICING_COMPANY_DISCOUNT_OVERLAP")
    @PutMapping("/company-discounts/{id}")
    ResponseEntity<DiscountView> updateDiscount(@PathVariable UUID id, @RequestBody DiscountUpdate r, @RequestHeader(name = "If-Match", required = false) String ifMatch) {
        DiscountView v = service.updateDiscount(id, r.discountPct(), r.validFrom(), r.validTo(), r.active(), ifMatch);
        return ResponseEntity.ok().eTag("\"" + v.version() + "\"").body(v);
    }
}
