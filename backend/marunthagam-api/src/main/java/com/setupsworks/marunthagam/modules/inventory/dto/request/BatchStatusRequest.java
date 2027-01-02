package com.setupsworks.marunthagam.modules.inventory.dto.request;

import com.setupsworks.marunthagam.modules.inventory.domain.BatchStatusRules;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(name = "BatchStatusRequest")
public record BatchStatusRequest(
        @NotNull @Size(max = 10) @Schema(description = "BLOCKED, RECALLED or ACTIVE") String status,
        @NotNull @Size(min = BatchStatusRules.REASON_MIN, max = BatchStatusRules.REASON_MAX) String reason) {
}
