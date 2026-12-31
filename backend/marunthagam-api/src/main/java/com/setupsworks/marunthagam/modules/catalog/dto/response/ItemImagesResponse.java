package com.setupsworks.marunthagam.modules.catalog.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** A medicine's photos and the limits, so the screen can say them before a file is picked. */
@Schema(name = "Images")
public record ItemImagesResponse(List<ItemImageResponse> images, int maxPerItem, long maxBytes) {
}
