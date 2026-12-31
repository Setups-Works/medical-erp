package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.time.Instant;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "Doctor")
public record DoctorResponse(UUID id, String name, String qualification, String regNo, String councilState,
        String councilStateName, String specialisation, String clinic, String phone, String line1, String line2,
        String pincode, String stateCode, String stateName, String district, String city, boolean active,
        Instant updatedAt, long version) {
}
