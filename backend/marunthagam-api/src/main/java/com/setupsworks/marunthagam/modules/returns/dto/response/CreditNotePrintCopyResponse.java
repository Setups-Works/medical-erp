package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.time.Instant;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "CreditNotePrintCopy")
public record CreditNotePrintCopyResponse(int copyNo, boolean duplicate, UUID printedBy, String printedByName, Instant printedAt) {
}
