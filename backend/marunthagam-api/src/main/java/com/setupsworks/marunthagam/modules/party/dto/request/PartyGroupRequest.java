package com.setupsworks.marunthagam.modules.party.dto.request;

import java.util.UUID;

/** Null takes the customer out of their group. */
public record PartyGroupRequest(UUID groupId) {
}
