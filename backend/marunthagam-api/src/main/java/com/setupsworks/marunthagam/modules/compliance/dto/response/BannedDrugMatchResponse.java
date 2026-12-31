package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "BannedDrugMatch")
public record BannedDrugMatchResponse(UUID noticeId, String title, String noticeComposition, String referenceNo, LocalDate notifiedOn,
        UUID itemId, String itemName, String itemComposition) {
}
