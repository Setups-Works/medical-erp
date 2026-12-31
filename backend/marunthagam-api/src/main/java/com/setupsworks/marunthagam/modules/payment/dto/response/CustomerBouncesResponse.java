package com.setupsworks.marunthagam.modules.payment.dto.response;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** One customer's bounces, newest first, and whether the customer is flagged. */
@Schema(name = "CustomerBounces")
public record CustomerBouncesResponse(UUID customerId, String customerName, int count, boolean flagged,
        List<ChequeBounceResponse> items) {
}
