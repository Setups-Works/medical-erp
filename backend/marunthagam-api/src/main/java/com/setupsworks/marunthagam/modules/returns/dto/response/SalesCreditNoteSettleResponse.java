package com.setupsworks.marunthagam.modules.returns.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SalesCreditNoteSettleOption")
public record SalesCreditNoteSettleResponse(String code, String label) {
}
