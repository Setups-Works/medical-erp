package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "OwnLicenceRow")
public record OwnLicenceRowResponse(UUID id, String companyName, UUID branchId, String branchName, String kind, String kindLabel, String number, LocalDate validTo, String status, Long daysLeft) {
}
