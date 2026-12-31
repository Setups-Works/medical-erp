package com.setupsworks.marunthagam.modules.party.dto.response;

import java.util.List;

import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists.LookupItem;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "PartyRegistrationOptions")
public record PartyRegistrationOptionsResponse(List<LookupItem> kinds, boolean emailAvailable, int ttlDays,
        boolean canManage, boolean canApprove) {
}
