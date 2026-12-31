package com.setupsworks.marunthagam.modules.catalog.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** The surviving medicine (its new version is the ETag) and the id of the one that was merged away. */
@Schema(name = "MergeResult")
public record ItemMergeResponse(ItemResponse item, UUID mergedId) {
}
