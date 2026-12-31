package com.setupsworks.marunthagam.modules.accounting.dto.request;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

@Schema(name = "MoveGroupRequest")
public record MoveLedgerGroupRequest(@NotNull(message = "Choose the group it sits under.") UUID parentId) {
}
