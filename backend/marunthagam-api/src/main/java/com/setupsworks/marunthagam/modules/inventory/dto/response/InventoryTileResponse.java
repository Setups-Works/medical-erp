package com.setupsworks.marunthagam.modules.inventory.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * One headline number. {@code value} is a decimal string, never a JSON number: money with 4 decimals, a count as
 * whole-number text. {@code status} NOT_AVAILABLE (with a {@code reason}, no value) stays in the contract for a figure that can't be worked out.
 */
@Schema(name = "InventoryTile")
public record InventoryTileResponse(String key, String status, String value, String reason) {
}
