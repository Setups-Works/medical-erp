package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * One headline figure. {@code value} is a decimal string (never a JSON number): money for MONEY, a whole number for
 * COUNT, and for TOP the best seller's name (null when nothing sold). {@code count} is the documents behind it.
 */
@Schema(name = "RetailTile")
public record RetailTileResponse(String key, String status, String kind, String value, Long count, List<RetailPartResponse> parts) {
}
