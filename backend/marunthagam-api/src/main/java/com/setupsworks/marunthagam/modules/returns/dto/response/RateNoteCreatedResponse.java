package com.setupsworks.marunthagam.modules.returns.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "RateNoteCreatedResponse")
public record RateNoteCreatedResponse(RateNoteDetailResponse detail, boolean replayed) {
}
