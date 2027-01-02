package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "ReorderBranch")
public record ReorderBranchResponse(UUID id, String name) {
}
