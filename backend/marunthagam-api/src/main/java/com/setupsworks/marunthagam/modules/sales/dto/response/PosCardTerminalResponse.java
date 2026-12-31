package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** A card machine in use at the branch. */
@Schema(name = "PosCardTerminal")
public record PosCardTerminalResponse(UUID id, String name, UUID branchId) {
}
