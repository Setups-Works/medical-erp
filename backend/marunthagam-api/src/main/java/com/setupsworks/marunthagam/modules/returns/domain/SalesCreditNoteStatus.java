package com.setupsworks.marunthagam.modules.returns.domain;

import java.util.Locale;
import java.util.Optional;

/** Status of a credit note given to a customer (closed list, also a CHECK on sales_credit_note.status). */
public enum SalesCreditNoteStatus {
    DRAFT, POSTED, CANCELLED;

    public static Optional<SalesCreditNoteStatus> parse(String text) {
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
