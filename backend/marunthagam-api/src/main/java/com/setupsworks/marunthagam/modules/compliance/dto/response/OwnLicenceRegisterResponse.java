package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.time.LocalDate;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "OwnLicenceRegister")
public record OwnLicenceRegisterResponse(LocalDate today, int expiringDays, long expired, long expiring, List<OwnLicenceRowResponse> items) {
}
