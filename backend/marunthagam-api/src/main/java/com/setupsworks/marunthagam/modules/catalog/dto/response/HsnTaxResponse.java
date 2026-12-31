package com.setupsworks.marunthagam.modules.catalog.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** The GST of an HSN today ({@code mapped} false when it has none). */
@Schema(name = "HsnTax")
public record HsnTaxResponse(String hsn, boolean mapped, UUID taxRateId, String rate, String cess, LocalDate validFrom) {
}
