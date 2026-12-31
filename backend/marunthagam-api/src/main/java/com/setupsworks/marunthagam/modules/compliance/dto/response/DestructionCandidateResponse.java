package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "DestructionCandidate")
public record DestructionCandidateResponse(UUID adjustmentId, String adjustmentNo, UUID branchId, String branchName, String reasonCode, String reasonLabel, LocalDate approvedOn, List<DestructionCandidateLineResponse> lines) {
}
