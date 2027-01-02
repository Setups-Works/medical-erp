package com.setupsworks.marunthagam.modules.purchase.dto.request;

import java.util.List;
import java.util.Map;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import jakarta.validation.Valid;

@Schema(name = "ImportMappingRequest")
public record ImportMappingRequest(@NotNull(message = "Choose the columns.") @Size(max = 20) Map<String, String> columns,
        @Size(max = 5000) List<@Valid ImportItemCodeRequest> items) {
}
