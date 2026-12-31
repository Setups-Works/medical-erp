package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** Amounts and rates as text. */
@Schema(name = "ServiceItemView")
public record ServiceItemResponse(UUID id, String name, String sacCode, String rate, String gstRate, boolean gstExempt,
        boolean active, long version) {
}
