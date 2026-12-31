package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** What the filters need: the settlements and the statuses, never hard-coded in the screen. */
@Schema(name = "SalesCreditNoteOptions")
public record SalesCreditNoteOptionsResponse(List<String> statuses, List<SalesCreditNoteSettleResponse> settleModes) {
}
