package com.setupsworks.marunthagam.modules.returns.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code replayed}: an earlier create with the same Idempotency-Key was returned. */
@Schema(name = "CustomerClaimCreated")
public record CustomerClaimCreatedResponse(CustomerClaimDetailResponse claim, boolean replayed) {
}
