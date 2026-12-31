package com.setupsworks.marunthagam.modules.catalog.dto.request;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(name = "RackItemsRequest")
public record RackItemsRequest(@NotNull @Size(min = 1, max = 200) List<@NotNull UUID> itemIds) {
}
