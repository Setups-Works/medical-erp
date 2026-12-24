package com.setupsworks.marunthagam.modules.returns.domain;

import java.util.Locale;
import java.util.Optional;

/** Status of a supplier debit note (closed list, also a CHECK on purchase_debit_note.status). */
public enum DebitNoteStatus {
    DRAFT, POSTED, CANCELLED;

    public static Optional<DebitNoteStatus> parse(String text) {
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
