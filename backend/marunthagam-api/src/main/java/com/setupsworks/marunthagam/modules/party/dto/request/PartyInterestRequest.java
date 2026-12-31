package com.setupsworks.marunthagam.modules.party.dto.request;

import jakarta.validation.constraints.Size;

/** Both or neither: an empty or missing pair clears the interest. */
public record PartyInterestRequest(@Size(max = 9) String ratePct, @Size(max = 50) String basis) {
}
