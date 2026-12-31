package com.setupsworks.marunthagam.modules.sales.web;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.dto.response.DistributorRateResponse;
import com.setupsworks.marunthagam.modules.sales.service.DistributorRateService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** The rate check on /wholesale/pricing: what a customer pays for a medicine and why. */
@RestController
@RequestMapping(path = "/api/v1/pricing", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiresPermission("pricing.rule.view")
@Tag(name = "Distributor pricing", description = "Margin price rules and company-wise discounts.")
class DistributorRateController {

    private final DistributorRateService service;

    DistributorRateController(DistributorRateService service) {
        this.service = service;
    }

    @Operation(operationId = "distributorRateCheck", summary = "The rate and company discount a customer gets for a medicine",
            description = "Needs pricing.rule.view. source LIST (an explicit rate on the customer's price list), MARGIN_RULE (worked out by the list's most specific rule from the latest MRP or cost, never above the MRP) or NONE. "
                    + "companyDiscountPct is the manufacturer's discount for the customer's rate level today, a default line discount.")
    @ApiResponse(responseCode = "200", description = "OK", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = DistributorRateResponse.class)))
    @ApiResponse(responseCode = "404", description = "PRICING_CUSTOMER_NOT_FOUND, PRICING_ITEM_NOT_FOUND")
    @GetMapping("/rate-check")
    DistributorRateResponse check(@RequestParam UUID customerId, @RequestParam UUID itemId) {
        return service.check(customerId, itemId);
    }
}
