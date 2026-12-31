package com.setupsworks.marunthagam.modules.party.dto.request;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Whole set of values: an empty or missing one clears that default. */
@Schema(name = "PartyTransportDefaultsRequest")
public record PartyTransportRequest(UUID transporterId,
        @Size(max = 50) @Pattern(regexp = "[A-Z0-9_]*", message = "Choose a transport mode from the list.") String transportMode,
        @Size(max = 50) @Pattern(regexp = "[A-Z0-9_]*", message = "Choose a vehicle type from the list.") String vehicleType) {
}
