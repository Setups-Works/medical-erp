package com.setupsworks.marunthagam.modules.taxation.dto.response;

import java.time.LocalDate;

import io.swagger.v3.oas.annotations.media.Schema;

/** A rate the screen can fill the add form with; nothing is saved until the person saves it. */
@Schema(name = "TaxRatePreset")
public record TaxRatePresetResponse(String code, String label, String note, String rate, String cess, LocalDate validFrom,
        String sourceUrl) {
}
