package com.setupsworks.marunthagam.modules.sales.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

/** One component of a bundle: how many packs go in one kit and the medicine with its sellable batches (CAT-26). */
@Schema(name = "PosBundlePart")
public record PosBundlePartResponse(String qty, PosItemResponse item) {
}
