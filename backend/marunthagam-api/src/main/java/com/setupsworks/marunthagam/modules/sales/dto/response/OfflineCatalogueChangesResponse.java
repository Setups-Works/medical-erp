package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** What changed: {@code catalogue} without its medicines, and the parts that differ. A part with no medicines is gone.
 * {@code extras} is null for an app that did not ask for it. */
@Schema(name = "OfflineCatalogueChanges")
public record OfflineCatalogueChangesResponse(OfflineCatalogueResponse catalogue, List<OfflinePartResponse> parts, OfflineExtrasResponse extras) {
}
