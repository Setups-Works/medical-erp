package com.setupsworks.marunthagam.modules.returns.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "RateNoteLineRequest")
public record RateNoteLineRequest(String gstRate, String taxable) {
}
