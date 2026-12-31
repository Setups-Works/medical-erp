package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "DebitNoteOptions")
public record DebitNoteOptionsResponse(List<String> statuses) {
}
