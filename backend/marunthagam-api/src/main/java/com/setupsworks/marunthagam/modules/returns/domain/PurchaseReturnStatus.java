package com.setupsworks.marunthagam.modules.returns.domain;

import java.util.Locale;
import java.util.Optional;

/** Status of a purchase return (closed list, also a CHECK on purchase_return.status): DRAFT, POSTED, CANCELLED. */
public enum PurchaseReturnStatus {
    DRAFT, POSTED, CANCELLED;

    public static Optional<PurchaseReturnStatus> parse(String text) {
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
