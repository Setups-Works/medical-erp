package com.setupsworks.marunthagam.modules.purchase.dto.request;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(name = "ImportItemCodeRequest")
public record ImportItemCodeRequest(@NotBlank(message = "Enter the supplier's code.") @Size(max = 60) String supplierCode,
        @NotNull(message = "Choose a medicine.") UUID itemId) {
}
