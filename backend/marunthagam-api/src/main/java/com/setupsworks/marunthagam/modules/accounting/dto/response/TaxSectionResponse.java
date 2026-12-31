package com.setupsworks.marunthagam.modules.accounting.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "TaxSection")
public record TaxSectionResponse(UUID id, String kind, String code, String name, String ratePct, String threshold,
        LocalDate effectiveFrom) {
}
