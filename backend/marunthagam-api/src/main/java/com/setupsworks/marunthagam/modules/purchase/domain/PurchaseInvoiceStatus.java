package com.setupsworks.marunthagam.modules.purchase.domain;

import java.util.Locale;
import java.util.Optional;

/**
 * The closed lifecycle of a purchase invoice (DATA_MODEL.md; also a CHECK on the table): DRAFT -> POSTED -> REVERSED.
 * A state machine, not a business list. Only the read side exists so far: nothing posts or reverses an invoice yet.
 */
public enum PurchaseInvoiceStatus {
    DRAFT, POSTED, REVERSED;

    /** The status for text typed in a filter (any case, spaces around ignored); empty when it is not a status. */
    public static Optional<PurchaseInvoiceStatus> parse(String text) {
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
