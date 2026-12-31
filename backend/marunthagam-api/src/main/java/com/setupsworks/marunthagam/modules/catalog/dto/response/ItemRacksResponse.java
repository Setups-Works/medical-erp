package com.setupsworks.marunthagam.modules.catalog.dto.response;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** The rack of one medicine at each branch that has set one. */
@Schema(name = "ItemRackPlaces")
public record ItemRacksResponse(List<Place> items) {

    @Schema(name = "ItemRackPlace")
    public record Place(UUID branchId, String branchName, UUID rackId, String rackCode, String rackName) {
    }
}
