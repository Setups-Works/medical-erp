package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.time.LocalDate;

import io.swagger.v3.oas.annotations.media.Schema;

/** The NPPA ceiling price in force today for the medicine, as the pharmacy recorded it (4 decimals as text). */
@Schema(name = "RestrictedAlertCeiling")
public record RestrictedAlertCeilingResponse(String ceilingPrice, LocalDate validFrom, LocalDate validTo,
        String notificationNo) {
}
