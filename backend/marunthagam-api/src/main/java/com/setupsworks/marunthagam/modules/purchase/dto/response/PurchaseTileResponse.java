package com.setupsworks.marunthagam.modules.purchase.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * One headline number. {@code value} is text, never a JSON number: a whole number for a count, 2 decimals for money.
 * {@code status} NOT_AVAILABLE (with a {@code reason} and no value) stays in the contract for a figure that can't be
 * worked out.
 */
@Schema(name = "PurchaseTile")
public record PurchaseTileResponse(String key, String status, String value, String reason) {
}
