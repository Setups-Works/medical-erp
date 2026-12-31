package com.setupsworks.marunthagam.modules.accounting.dto.request;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(name = "NewGroupRequest")
public record NewLedgerGroupRequest(@NotNull(message = "Choose the group it sits under.") UUID parentId,
        @NotBlank(message = "Enter a name.") @Size(max = 120) String name) {
}
