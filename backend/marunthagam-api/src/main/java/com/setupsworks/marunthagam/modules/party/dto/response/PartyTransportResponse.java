package com.setupsworks.marunthagam.modules.party.dto.response;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists.LookupItem;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * {@code enabled}: the tenant setting; when off the values are still shown but cannot be changed.
 * {@code transporterActive} is false when the saved transporter has since been switched off (the default stays and is
 * flagged). The two option lists are what the screen offers.
 */
@Schema(name = "PartyTransportDefaults")
public record PartyTransportResponse(UUID partyId, boolean enabled, String transporterId, String transporterName,
        Boolean transporterActive, String transportMode, String transportModeLabel, String vehicleType,
        String vehicleTypeLabel, long version, List<LookupItem> transportModes, List<LookupItem> vehicleTypes) {
}
