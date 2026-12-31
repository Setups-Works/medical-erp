package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.time.LocalDate;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PartyLicenceRegister")
public record PartyLicenceRegisterResponse(LocalDate today, int expiringDays, List<PartyLicenceRowResponse> items, int page, int size, long totalItems, int totalPages) {
}
