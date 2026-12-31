package com.setupsworks.marunthagam.modules.pricing.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code enabled}: false when the business doesn't hold sales to these caps; then everything is allowed. */
@Schema(name = "Result")
public record DiscountPolicyResponse(boolean enabled, String requestedDiscountPct, String maxDiscountPct, boolean allowed,
        boolean approvalRequired) {
}
