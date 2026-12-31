package com.setupsworks.marunthagam.modules.pricing.web;

import com.setupsworks.marunthagam.modules.pricing.dto.request.DiscountPolicyRequest;
import com.setupsworks.marunthagam.modules.pricing.dto.response.DiscountPolicyResponse;
import com.setupsworks.marunthagam.modules.pricing.service.DiscountPolicyService;
import com.setupsworks.marunthagam.security.RequiresPermission;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Evaluates item, category, party, role and business discount caps for a sale line. */
@RestController
@RequestMapping(path = "/api/v1/pricing/discount-policy", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Discount policy", description = "Evaluate configured discount caps. Does not post or change a sale.")
class DiscountPolicyController {

    private final DiscountPolicyService service;

    DiscountPolicyController(DiscountPolicyService service) {
        this.service = service;
    }

    @Operation(summary = "Check a requested sale discount against configured caps",
            description = "When cap enforcement is disabled, returns allowed=true without looking up item or party "
                    + "caps. Over-cap discounts return approvalRequired=true; this endpoint does not create an approval.")
    @ApiResponse(responseCode = "200", description = "The cap decision")
    @ApiResponse(responseCode = "400", description = "PRICING_DISCOUNT_INVALID or field errors")
    @ApiResponse(responseCode = "403", description = "COMMON_PERMISSION_DENIED")
    @ApiResponse(responseCode = "404", description = "PRICING_ITEM_NOT_FOUND, PRICING_PARTY_NOT_FOUND")
    @PostMapping(path = "/check", consumes = MediaType.APPLICATION_JSON_VALUE)
    @RequiresPermission("pricing.discount.evaluate")
    DiscountPolicyResponse check(@Valid @RequestBody DiscountPolicyRequest request) {
        return service.evaluate(request);
    }
}
