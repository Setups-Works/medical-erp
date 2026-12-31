package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.List;

import com.setupsworks.marunthagam.modules.sales.api.DispensingFacts.DoctorRef;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PosDoctors")
public record PosDoctorsResponse(List<DoctorRef> items) {
}
