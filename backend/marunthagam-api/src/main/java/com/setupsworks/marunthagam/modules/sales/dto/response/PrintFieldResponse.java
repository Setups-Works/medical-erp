package com.setupsworks.marunthagam.modules.sales.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PrintDesignField")
public record PrintFieldResponse(String code, String label, boolean defaultOn) {
}
