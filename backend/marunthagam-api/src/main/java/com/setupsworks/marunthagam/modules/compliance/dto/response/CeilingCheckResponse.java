package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code entry} is null when the medicine has no ceiling on the date. */
@Schema(name = "CeilingCheck")
public record CeilingCheckResponse(UUID itemId, LocalDate date, CeilingEntryResponse entry) {
}
