package com.setupsworks.marunthagam.modules.purchase.dto.request;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotNull;

@Schema(name = "InboxSettingsRequest")
public record InboxSettingsRequest(@NotNull(message = "Choose a branch.") UUID branchId, Boolean newAddress) {
}
