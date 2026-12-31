package com.setupsworks.marunthagam.modules.party.dto.response;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.tenancy.api.LookupLists.LookupItem;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code pan} is masked for a person who may not see it in full. The two lists are what the screen offers. */
@Schema(name = "PartyTaxView")
public record PartyTaxResponse(UUID partyId, String partyType, String gstin, String pan, boolean relatedParty,
        boolean tdsApplicable, String tdsSection, String msmeCategory, String udyamNo, Integer msmeAgreementDays,
        int msmeMaxDays, boolean hasUdyamCertificate, long version, List<LookupItem> tdsSections,
        List<LookupItem> msmeCategories) {
}
