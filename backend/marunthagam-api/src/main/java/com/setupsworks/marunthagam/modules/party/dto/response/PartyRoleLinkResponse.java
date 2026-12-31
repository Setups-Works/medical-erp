package com.setupsworks.marunthagam.modules.party.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PartyRoleLinkView")
public record PartyRoleLinkResponse(UUID id, UUID supplierId, String supplierName, UUID customerId,
        String customerName, long version) {
}
