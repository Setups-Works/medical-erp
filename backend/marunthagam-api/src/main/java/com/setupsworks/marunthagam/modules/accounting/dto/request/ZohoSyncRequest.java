package com.setupsworks.marunthagam.modules.accounting.dto.request;

import java.time.LocalDate;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotNull;

@Schema(name = "ZohoSyncRequest")
public record ZohoSyncRequest(@NotNull LocalDate from, @NotNull LocalDate to) {
}
