package com.setupsworks.marunthagam.modules.purchase.dto.request;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(name = "ShortBookRequest")
public record ShortBookRequest(UUID branchId, @NotNull(message = "Choose a medicine.") UUID itemId,
        @Size(max = 20) String qty, @Size(max = 200) String note) {
}
