package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code matches} are the ACTIVE entries covering the medicine (and batch); {@code blocked} = any match. */
@Schema(name = "BannedDrugCheck")
public record BannedDrugCheckResponse(UUID itemId, String batchNo, boolean blocked, String mode, List<BannedDrugResponse> matches) {
}
