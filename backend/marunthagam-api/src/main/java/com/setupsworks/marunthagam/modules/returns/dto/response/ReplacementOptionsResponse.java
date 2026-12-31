package com.setupsworks.marunthagam.modules.returns.dto.response;

import java.time.LocalDate;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ReplacementOptions")
public record ReplacementOptionsResponse(List<ReplacementBranchResponse> branches, List<String> statuses, int maxLines, int notesMaxLength, int reasonMaxLength, LocalDate today) {
}
