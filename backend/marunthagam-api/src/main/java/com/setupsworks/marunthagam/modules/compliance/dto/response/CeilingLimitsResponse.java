package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.time.LocalDate;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "CeilingLimits")
public record CeilingLimitsResponse(int notificationNoMax, int noteMax, String maxPrice, LocalDate earliestDate,
        int maxFutureDays, int searchMinChars) {
}
