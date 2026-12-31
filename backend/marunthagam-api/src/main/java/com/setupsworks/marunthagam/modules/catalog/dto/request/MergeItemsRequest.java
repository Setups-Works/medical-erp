package com.setupsworks.marunthagam.modules.catalog.dto.request;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** Ids and the versions the person saw; messages match the Zod schema {@code itemMergeForm}. */
@Schema(name = "ItemMergeRequest")
public record MergeItemsRequest(
        @NotNull(message = "Choose the medicine to keep.") UUID keepId,
        @NotNull(message = "Choose the medicine to merge.") UUID mergeId,
        @NotNull(message = "Reload the medicines and try again.")
        @Min(value = 0, message = "Reload the medicines and try again.") Long keepVersion,
        @NotNull(message = "Reload the medicines and try again.")
        @Min(value = 0, message = "Reload the medicines and try again.") Long mergeVersion) {
}
