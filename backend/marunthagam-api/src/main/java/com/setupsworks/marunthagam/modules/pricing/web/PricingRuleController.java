package com.setupsworks.marunthagam.modules.pricing.web;

import java.util.UUID;

import com.setupsworks.marunthagam.common.web.Versions;
import com.setupsworks.marunthagam.modules.pricing.dto.request.CreateCompanyDiscountRequest;
import com.setupsworks.marunthagam.modules.pricing.dto.request.CreatePriceRuleRequest;
import com.setupsworks.marunthagam.modules.pricing.dto.request.UpdateCompanyDiscountRequest;
import com.setupsworks.marunthagam.modules.pricing.dto.request.UpdatePriceRuleRequest;
import com.setupsworks.marunthagam.modules.pricing.dto.response.CompanyDiscountPageResponse;
import com.setupsworks.marunthagam.modules.pricing.dto.response.CompanyDiscountResponse;
import com.setupsworks.marunthagam.modules.pricing.dto.response.PriceRulePageResponse;
import com.setupsworks.marunthagam.modules.pricing.dto.response.PriceRuleResponse;
import com.setupsworks.marunthagam.modules.pricing.service.PricingRuleService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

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

/** Margin price rules (PRC-03) and company-wise discounts (PRC-11) for /wholesale/pricing. Permissions are checked here. */
@RestController
@RequestMapping(path = "/api/v1", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Distributor pricing", description = "Margin price rules and company-wise discounts.")
class PricingRuleController {

    private static final String VIEW = "pricing.rule.view";
    private static final String MANAGE = "pricing.rule.manage";

    private final PricingRuleService service;

    PricingRuleController(PricingRuleService service) {
        this.service = service;
    }

    @Operation(operationId = "listPriceRules", summary = "Margin price rules, by price list",
            description = "Needs pricing.rule.view. status ACTIVE | INACTIVE | ALL (default). A rule works out the rate of a medicine on a price list when the list has no explicit rate: MRP less a percent (PTR = MRP - 20%) or cost plus a percent, never above the MRP. "
                    + "Scope ALL, MANUFACTURER or ITEM; the most specific rule wins, an explicit list rate always wins.")
    @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = PriceRulePageResponse.class)))
    @GetMapping("/price-rules")
    @RequiresPermission(VIEW)
    PriceRulePageResponse rules(@RequestParam(required = false) UUID priceListId, @RequestParam(required = false) String status, @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.rules(priceListId, status, page, size);
    }

    @Operation(operationId = "addPriceRule", summary = "Add a margin price rule", description = "Needs pricing.rule.manage. One active rule per price list and scope (409 PRICING_RULE_DUPLICATE).")
    @ApiResponse(responseCode = "201", description = "Added", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = PriceRuleResponse.class)))
    @ApiResponse(responseCode = "400", description = "PRICING_RULE_SCOPE_INVALID, PRICING_RULE_KIND_INVALID, PRICING_RULE_PCT_INVALID")
    @ApiResponse(responseCode = "404", description = "PRICING_PRICE_LIST_NOT_FOUND, PRICING_MANUFACTURER_NOT_FOUND, PRICING_ITEM_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "PRICING_RULE_DUPLICATE")
    @PostMapping("/price-rules")
    @RequiresPermission(MANAGE)
    ResponseEntity<PriceRuleResponse> addRule(@RequestBody CreatePriceRuleRequest r) {
        PriceRuleResponse v = service.addRule(r);
        return ResponseEntity.status(HttpStatus.CREATED).eTag("\"" + v.version() + "\"").body(v);
    }

    @Operation(operationId = "updatePriceRule", summary = "Change a margin price rule or switch it off", description = "Needs pricing.rule.manage; If-Match carries the version. The price list and scope can't change.")
    @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = PriceRuleResponse.class)))
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, PRICING_RULE_DUPLICATE")
    @PutMapping("/price-rules/{id}")
    @RequiresPermission(MANAGE)
    ResponseEntity<PriceRuleResponse> updateRule(@PathVariable UUID id, @RequestBody UpdatePriceRuleRequest r, @RequestHeader(name = "If-Match", required = false) String ifMatch) {
        PriceRuleResponse v = service.updateRule(id, r, Versions.fromIfMatch(ifMatch));
        return ResponseEntity.ok().eTag("\"" + v.version() + "\"").body(v);
    }

    @Operation(operationId = "listCompanyDiscounts", summary = "Company-wise (manufacturer-wise) discounts",
            description = "Needs pricing.rule.view. A discount percent for a manufacturer's medicines, for everyone (no price list) or for the customers on one price list, between dates. status ACTIVE | INACTIVE | ALL (default).")
    @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = CompanyDiscountPageResponse.class)))
    @GetMapping("/company-discounts")
    @RequiresPermission(VIEW)
    CompanyDiscountPageResponse discounts(@RequestParam(required = false) String status, @RequestParam(defaultValue = "0") @Min(0) int page, @RequestParam(defaultValue = "25") @Min(1) @Max(100) int size) {
        return service.discounts(status, page, size);
    }

    @Operation(operationId = "addCompanyDiscount", summary = "Add a company-wise discount", description = "Needs pricing.rule.manage. Two active discounts of one manufacturer and price list may not overlap in dates (409 PRICING_COMPANY_DISCOUNT_OVERLAP). validFrom defaults to today.")
    @ApiResponse(responseCode = "201", description = "Added", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = CompanyDiscountResponse.class)))
    @ApiResponse(responseCode = "400", description = "PRICING_DISCOUNT_INVALID, PRICING_DATES_INVALID")
    @ApiResponse(responseCode = "404", description = "PRICING_MANUFACTURER_NOT_FOUND, PRICING_PRICE_LIST_NOT_FOUND")
    @ApiResponse(responseCode = "409", description = "PRICING_COMPANY_DISCOUNT_OVERLAP")
    @PostMapping("/company-discounts")
    @RequiresPermission(MANAGE)
    ResponseEntity<CompanyDiscountResponse> addDiscount(@RequestBody CreateCompanyDiscountRequest r) {
        CompanyDiscountResponse v = service.addDiscount(r);
        return ResponseEntity.status(HttpStatus.CREATED).eTag("\"" + v.version() + "\"").body(v);
    }

    @Operation(operationId = "updateCompanyDiscount", summary = "Change a company-wise discount or switch it off", description = "Needs pricing.rule.manage; If-Match carries the version. The manufacturer and price list can't change.")
    @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = CompanyDiscountResponse.class)))
    @ApiResponse(responseCode = "409", description = "COMMON_VERSION_CONFLICT, PRICING_COMPANY_DISCOUNT_OVERLAP")
    @PutMapping("/company-discounts/{id}")
    @RequiresPermission(MANAGE)
    ResponseEntity<CompanyDiscountResponse> updateDiscount(@PathVariable UUID id, @RequestBody UpdateCompanyDiscountRequest r, @RequestHeader(name = "If-Match", required = false) String ifMatch) {
        CompanyDiscountResponse v = service.updateDiscount(id, r, Versions.fromIfMatch(ifMatch));
        return ResponseEntity.ok().eTag("\"" + v.version() + "\"").body(v);
    }
}
