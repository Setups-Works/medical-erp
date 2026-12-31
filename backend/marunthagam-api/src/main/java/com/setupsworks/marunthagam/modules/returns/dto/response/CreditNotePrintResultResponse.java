package com.setupsworks.marunthagam.modules.returns.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "CreditNotePrintResult")
public record CreditNotePrintResultResponse(CreditNotePrintCopyResponse copy, int printCount, boolean replayed) {
}
