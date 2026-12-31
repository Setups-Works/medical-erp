package com.setupsworks.marunthagam.modules.payment.dto.request;

import com.setupsworks.marunthagam.modules.payment.domain.CollectionRules;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(name = "CollectionCancelRequest")
public record CancelCollectionSheetRequest(
        @NotNull @Size(min = 1, max = CollectionRules.REASON_MAX) String reason) {
}
