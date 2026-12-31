package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.time.Instant;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(name = "OfflineBillSend")
public record OfflineBillSendRequest(@NotNull UUID deviceId, @NotNull UUID key, @NotNull Instant issuedAt,
        @NotBlank @Size(max = 100000) String payload, @NotBlank @Size(max = 200) String signature) {
}
