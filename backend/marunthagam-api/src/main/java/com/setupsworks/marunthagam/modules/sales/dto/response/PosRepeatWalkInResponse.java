package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.LocalDate;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PosRepeatWalkIn")
public record PosRepeatWalkInResponse(String mobile, String name, long visits, java.time.LocalDate lastVisit, String total) {
}
