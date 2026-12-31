package com.setupsworks.marunthagam.modules.sales.dto.request;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

@Schema(name = "EwayPrepareRequest")
public record EwayPrepareRequest(@NotNull UUID invoiceId, @NotNull @Valid EwayPartBRequest partB) {
}
