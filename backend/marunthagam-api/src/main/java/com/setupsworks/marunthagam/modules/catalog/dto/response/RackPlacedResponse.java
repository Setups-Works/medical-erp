package com.setupsworks.marunthagam.modules.catalog.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code placed} counts the medicines that were new to this rack; the others were already on it. */
@Schema(name = "RackPlaced")
public record RackPlacedResponse(int placed, RackResponse rack) {
}
