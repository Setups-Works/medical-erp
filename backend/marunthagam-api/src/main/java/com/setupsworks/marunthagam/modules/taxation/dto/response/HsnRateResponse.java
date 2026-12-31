package com.setupsworks.marunthagam.modules.taxation.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "HsnRate")
public record HsnRateResponse(UUID id, String hsn, UUID taxRateId, String rate, String cess, LocalDate validFrom,
        LocalDate validTo, Instant updatedAt, long version) {
}
