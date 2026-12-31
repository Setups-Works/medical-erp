package com.setupsworks.marunthagam.modules.party.dto.request;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** Ids and the versions the person saw; messages match the Zod schema {@code partyMergeForm}. */
@Schema(name = "PartyMergeRequest")
public record PartyMergeRequest(
        @NotNull(message = "Choose the party to keep.") UUID keepId,
        @NotNull(message = "Choose the party to merge.") UUID mergeId,
        @NotNull(message = "Reload the parties and try again.")
        @Min(value = 0, message = "Reload the parties and try again.") Long keepVersion,
        @NotNull(message = "Reload the parties and try again.")
        @Min(value = 0, message = "Reload the parties and try again.") Long mergeVersion,
        Boolean confirmGstinDiffers) {
}
