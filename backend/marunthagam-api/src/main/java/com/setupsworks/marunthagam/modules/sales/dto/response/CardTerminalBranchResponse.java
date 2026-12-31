package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "CardTerminalBranch")
public record CardTerminalBranchResponse(UUID id, String name) {
}
