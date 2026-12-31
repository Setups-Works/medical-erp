package com.setupsworks.marunthagam.modules.party.dto.request;

import jakarta.validation.constraints.Size;

/** {@code side}: DR = they owe us, CR = we owe them. An empty or zero amount removes the opening balance. */
public record OpeningBalanceRequest(@Size(max = 20) String amount, @Size(max = 2) String side) {
}
