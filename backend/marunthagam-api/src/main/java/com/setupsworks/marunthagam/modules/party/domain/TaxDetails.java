package com.setupsworks.marunthagam.modules.party.domain;

/** A {@link Party}'s income-tax and MSME details (PTY-22, PTY-23), already checked; null = not set. */
public record TaxDetails(StoredPan pan, boolean relatedParty, boolean tdsApplicable, String tdsSection,
        String msmeCategory, String udyamNo, Integer msmeAgreementDays) {
}
