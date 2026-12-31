package com.setupsworks.marunthagam.modules.returns.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "RateNoteLineView")
public record RateNoteLineResponse(String gstRate, String taxable, String cgst, String sgst, String igst) {
}
