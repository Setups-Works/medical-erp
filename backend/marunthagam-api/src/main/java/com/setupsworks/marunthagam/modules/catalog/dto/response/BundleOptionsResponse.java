package com.setupsworks.marunthagam.modules.catalog.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "BundleOptions")
public record BundleOptionsResponse(int minComponents, int maxComponents, int nameMax, int codeMax) {
}
