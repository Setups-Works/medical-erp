package com.setupsworks.marunthagam.modules.returns.domain;

import java.util.Locale;
import java.util.Optional;

/**
 * The closed lifecycle of a supplier claim (a state machine, also a CHECK on supplier_claim.status):
 * OPEN -> SUBMITTED -> SETTLED or REJECTED, and OPEN -> CANCELLED. SETTLED, REJECTED and CANCELLED never change again.
 * ⚠ The transitions are this task's own rule (Prakalya to confirm).
 */
public enum SupplierClaimStatus {
    OPEN, SUBMITTED, SETTLED, REJECTED, CANCELLED;

    public boolean canSubmit() {
        return this == OPEN;
    }

    public boolean canCancel() {
        return this == OPEN;
    }

    /** A credit note arrives, or the supplier refuses, only for a claim that was sent. */
    public boolean canAnswer() {
        return this == SUBMITTED;
    }

    public static Optional<SupplierClaimStatus> parse(String text) {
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
