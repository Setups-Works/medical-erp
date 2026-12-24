package com.setupsworks.marunthagam.modules.returns.domain;

import java.util.Locale;
import java.util.Optional;

/**
 * The closed lifecycle of a customer (retailer) claim, also a CHECK on customer_claim.status:
 * OPEN -> RESOLVED (credit note given) or REJECTED, and OPEN -> CANCELLED. The last three never change again.
 * ⚠ The transitions are this task's own rule (Prakalya to confirm).
 */
public enum CustomerClaimStatus {
    OPEN, RESOLVED, REJECTED, CANCELLED;

    /** Resolve, refuse and cancel are all only possible while the claim is open. */
    public boolean canAnswer() {
        return this == OPEN;
    }

    public static Optional<CustomerClaimStatus> parse(String text) {
        if (text == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(valueOf(text.trim().toUpperCase(Locale.ROOT)));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
