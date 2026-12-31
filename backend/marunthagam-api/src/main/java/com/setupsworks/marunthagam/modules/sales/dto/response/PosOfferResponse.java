package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** An offer on the bill (PRC-15); {@code couponCode} when a code brought it. */
@Schema(name = "PosOffer")
public record PosOfferResponse(UUID offerId, String name, String couponCode, String discount) {
}
