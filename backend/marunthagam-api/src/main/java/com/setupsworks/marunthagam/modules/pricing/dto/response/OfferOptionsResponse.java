package com.setupsworks.marunthagam.modules.pricing.dto.response;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code everyBranch}: this person may make an offer for all branches at once. */
@Schema(name = "OfferOptions")
public record OfferOptionsResponse(List<Choice> branches, boolean everyBranch, List<Choice> segments,
        List<Choice> categories, boolean prescriptionItems) {

    @Schema(name = "OfferChoice")
    public record Choice(UUID id, String name) {
    }
}
