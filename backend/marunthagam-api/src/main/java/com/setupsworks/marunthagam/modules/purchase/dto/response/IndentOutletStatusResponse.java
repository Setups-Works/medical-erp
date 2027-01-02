package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.util.Map;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "IndentOutletStatus")
public record IndentOutletStatusResponse(UUID branchId, String branchName, Map<String, Long> byStatus, long total) {
}
