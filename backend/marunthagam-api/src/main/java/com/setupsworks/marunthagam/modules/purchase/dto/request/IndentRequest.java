package com.setupsworks.marunthagam.modules.purchase.dto.request;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "IndentNew")
public record IndentRequest(UUID branchId, LocalDate neededBy, String notes, String source, List<IndentLineRequest> lines) {
}
