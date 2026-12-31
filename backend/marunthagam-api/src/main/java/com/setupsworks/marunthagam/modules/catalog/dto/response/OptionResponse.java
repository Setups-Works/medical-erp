package com.setupsworks.marunthagam.modules.catalog.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

/** A code of a platform list with its label. */
@Schema(name = "Option")
public record OptionResponse(String code, String label) {
}
