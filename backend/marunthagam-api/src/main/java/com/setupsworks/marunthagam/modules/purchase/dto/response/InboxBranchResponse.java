package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "InboxBranch")
public record InboxBranchResponse(UUID id, String name) {
}
