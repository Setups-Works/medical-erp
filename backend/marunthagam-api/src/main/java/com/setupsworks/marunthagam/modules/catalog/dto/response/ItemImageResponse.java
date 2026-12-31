package com.setupsworks.marunthagam.modules.catalog.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** A photo of a medicine; position 1 is the main one. */
@Schema(name = "Image")
public record ItemImageResponse(UUID id, int position, String name, String contentType, long sizeBytes) {
}
