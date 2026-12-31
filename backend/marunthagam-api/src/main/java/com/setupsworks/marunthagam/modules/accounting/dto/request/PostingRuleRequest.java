package com.setupsworks.marunthagam.modules.accounting.dto.request;

import java.time.LocalDate;

/** From {@code effectiveFrom} on, this part of the document posts to the ledger. */
public record PostingRuleRequest(String event, String role, String ledgerCode, LocalDate effectiveFrom) {
}
