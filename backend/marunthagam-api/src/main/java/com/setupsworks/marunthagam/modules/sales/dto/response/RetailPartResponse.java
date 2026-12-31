package com.setupsworks.marunthagam.modules.sales.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

/** One named amount inside a tile (a payment mode or a medicine). */
@Schema(name = "RetailPart")
public record RetailPartResponse(String label, String value) {
}
