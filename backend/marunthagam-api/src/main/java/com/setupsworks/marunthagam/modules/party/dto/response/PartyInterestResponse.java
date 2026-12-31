package com.setupsworks.marunthagam.modules.party.dto.response;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists.LookupItem;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code enabled}: the business has switched interest on overdue on. {@code bases}: what the screen offers. */
@Schema(name = "PartyInterestTermsView")
public record PartyInterestResponse(UUID partyId, boolean enabled, String ratePct, String basis, String basisLabel,
        long version, List<LookupItem> bases) {
}
