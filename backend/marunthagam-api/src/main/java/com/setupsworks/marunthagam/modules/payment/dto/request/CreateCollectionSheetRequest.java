package com.setupsworks.marunthagam.modules.payment.dto.request;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.payment.domain.CollectionRules;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(name = "CollectionSheetCreateRequest")
public record CreateCollectionSheetRequest(@NotNull UUID salesmanId, UUID branchId,
        @Size(max = CollectionRules.NOTES_MAX) String notes, @NotEmpty @Valid List<CollectionBillRequest> invoices) {
}
