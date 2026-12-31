package com.setupsworks.marunthagam.modules.returns.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "RateNoteSettle")
public record RateNoteSettleResponse(String code, String label) {
}
