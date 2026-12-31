package com.setupsworks.marunthagam.modules.taxation.dto.request;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(name = "ItcBlockRequest")
public record ItcBlockRequest(@NotNull UUID invoiceId, @Size(max = 200) String reason) {
}
