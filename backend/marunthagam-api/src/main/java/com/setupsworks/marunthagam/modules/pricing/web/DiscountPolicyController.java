package com.setupsworks.marunthagam.modules.pricing.web;

import java.util.UUID;

import com.setupsworks.marunthagam.modules.pricing.service.DiscountPolicyService;
import com.setupsworks.marunthagam.modules.pricing.service.DiscountPolicyService.Request;
import com.setupsworks.marunthagam.modules.pricing.service.DiscountPolicyService.Result;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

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

    record DiscountPolicyRequest(@NotNull UUID itemId, UUID partyId,
            @NotBlank @Size(max = 6) @Pattern(regexp = "^\\d{1,3}(\\.\\d{1,2})?$") String discountPct) {
    }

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
    Result check(@Valid @RequestBody DiscountPolicyRequest request) {
        return service.evaluate(new Request(request.itemId(), request.partyId(), request.discountPct()));
    }
}
