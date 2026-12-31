package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.Instant;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "SalesPrintCopy")
public record SalesPrintCopyResponse(int copyNo, boolean duplicate, String template, UUID printedBy, String printedByName,
        Instant printedAt) {
}
