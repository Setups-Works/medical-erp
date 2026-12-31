package com.setupsworks.marunthagam.modules.party.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code gstStatus} is null when the GSTIN was never checked; {@code warning} is null when nothing needs saying. */
@Schema(name = "CustomerSaleCheck")
public record CustomerSaleCheckResponse(UUID customerId, String name, String gstStatus, LocalDate gstCheckedOn,
        String warning) {
}
