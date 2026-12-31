package com.setupsworks.marunthagam.modules.compliance.dto.request;

import java.time.LocalDate;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;

@Schema(name = "HealthRequest")
public record HealthRequest(@Size(max = 50) String gender, Integer birthYear, java.time.LocalDate birthDate,
        @Size(max = 500, message = "Keep the allergy note under 500 characters.") String allergies,
        @Size(max = 500, message = "Keep the long-term conditions under 500 characters.") String chronicConditions,
        @Size(max = 120, message = "Keep the doctor's name under 120 characters.") String regularDoctor,
        @Size(max = 20, message = "An ABHA number has 14 digits.") String abhaNumber, Boolean consent) {
@Override
    public String toString() {
        return "HealthRequest";
    }
}
