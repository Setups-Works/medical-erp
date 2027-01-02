package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "IndentOutletBreakdown")
public record IndentOutletQtyResponse(UUID lineId, UUID indentId, String indentNo, UUID branchId, String branchName, LocalDate neededBy,
        String qty) {
}
