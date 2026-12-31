package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "CardTerminal")
public record CardTerminalResponse(UUID id, UUID branchId, String branchName, String name, String provider, String terminalCode,
        boolean active, long version) {
}
