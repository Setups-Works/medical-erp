package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PartyLicenceRow")
public record PartyLicenceRowResponse(UUID id, UUID partyId, String partyName, String partyType, String kind, String kindLabel, String form, String number, LocalDate validFrom, LocalDate validTo, String status, long daysLeft) {
}
