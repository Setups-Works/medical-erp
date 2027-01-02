package com.setupsworks.marunthagam.modules.purchase.dto.request;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "IndentSendRequest")
public record IndentSendRequest(UUID indentId, UUID fromBranchId, List<IndentSendLineRequest> lines, String notes) {
}
