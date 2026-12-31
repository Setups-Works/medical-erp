package com.setupsworks.marunthagam.modules.returns.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

/** The tenant's return policy, so the form can say what will be accepted. */
@Schema(name = "Policy")
public record CustomerClaimPolicyResponse(boolean expiryEnabled, int expiryDaysBefore, int expiryDaysAfter, boolean breakageEnabled,
        int breakageDays) {
}
