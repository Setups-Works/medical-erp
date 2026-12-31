package com.setupsworks.marunthagam.modules.catalog.dto.response;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** The companies a brand can point at. */
@Schema(name = "BrandOptions")
public record BrandOptionsResponse(List<Maker> manufacturers) {

    @Schema(name = "MakerOption")
    public record Maker(UUID id, String name) {
    }
}
