package com.setupsworks.marunthagam.modules.taxation.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "TaxRatePresets")
public record TaxRatePresetsResponse(List<TaxRatePresetResponse> items) {
}
