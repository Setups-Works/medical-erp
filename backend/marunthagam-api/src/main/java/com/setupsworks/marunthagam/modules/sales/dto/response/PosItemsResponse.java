package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code similar}: nothing matched as typed, so these only look alike and the person must choose one (POS-02). */
@Schema(name = "PosItems")
public record PosItemsResponse(List<PosItemResponse> items, List<PosBundleResponse> bundles, boolean similar) {
}
