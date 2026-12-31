package com.setupsworks.marunthagam.modules.party.dto.response;

import java.time.Instant;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** What the list shows plus the state's name, the profile and, once merged, the party that replaced this one. */
@Schema(name = "CustomerDetail")
public record CustomerDetailResponse(UUID id, String type, String code, String name, String printName, String gstin,
        String stateCode, String stateName, String phone, Integer creditDays, boolean active, Instant createdAt,
        Instant updatedAt, long version, PartyProfileResponse profile, UUID mergedIntoId, String mergedIntoName) {
}
