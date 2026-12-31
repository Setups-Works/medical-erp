package com.setupsworks.marunthagam.modules.party.dto.request;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

/** The whole set of values; blank text means "none". A masked PAN sent back unchanged keeps the stored one. */
public record PartyTaxRequest(@Size(max = 10) String pan, boolean relatedParty, boolean tdsApplicable,
        @Size(max = 50) String tdsSection, @Size(max = 50) String msmeCategory, @Size(max = 30) String udyamNo,
        @Min(1) @Max(45) Integer msmeAgreementDays) {
}
