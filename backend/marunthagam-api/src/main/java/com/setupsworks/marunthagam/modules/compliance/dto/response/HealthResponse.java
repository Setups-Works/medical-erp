package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.time.Instant;
import java.time.LocalDate;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code toString} never shows the values. */
@Schema(name = "Health")
public record HealthResponse(String gender, Integer birthYear, LocalDate birthDate, String allergies,
        String chronicConditions, String regularDoctor, String abhaNumber, Instant consentAt, String consentVersion,
        Long version) {
@Override
    public String toString() {
        return "Health[version=" + version + "]";
    }
}
