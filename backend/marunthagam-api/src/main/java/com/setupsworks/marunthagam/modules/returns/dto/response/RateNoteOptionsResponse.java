package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "RateNoteOptions")
public record RateNoteOptionsResponse(List<RateNoteSettleResponse> settleModes, int notesMax, int linesMax) {
}
