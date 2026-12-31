package com.setupsworks.marunthagam.modules.inventory.domain;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * The closed list of stock movement types of DATA_MODEL.md ({@code inventory_movement.movement_type}). It mirrors the
 * database CHECK constraint, so it is a fixed vocabulary of the ledger, not a business option; the API sends the list
 * to the UI so the screen never keeps its own copy.
 */
public enum MovementType {
    PURCHASE, SALE, SALES_RETURN, PURCHASE_RETURN, EXPIRY_RETURN, TRANSFER_OUT, TRANSFER_IN, ADJUSTMENT, OPENING, COUNT, VOUCHER_IN, VOUCHER_OUT, JOURNAL_IN, JOURNAL_OUT;

    public static List<String> names() {
        return Arrays.stream(values()).map(Enum::name).toList();
    }

    /** Exact (case-sensitive) match, so {@code type=sale} is refused rather than guessed. */
    public static Optional<MovementType> parse(String text) {
        return Arrays.stream(values()).filter(t -> t.name().equals(text)).findFirst();
    }
}
