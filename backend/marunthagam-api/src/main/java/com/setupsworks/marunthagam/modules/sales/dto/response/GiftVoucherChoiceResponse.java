package com.setupsworks.marunthagam.modules.sales.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "GiftVoucherChoice")
public record GiftVoucherChoiceResponse(String code, String label) {
}
