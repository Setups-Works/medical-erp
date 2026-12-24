package com.setupsworks.marunthagam.modules.purchase.domain;

/**
 * The closed lifecycle of a goods received note (a state machine, not a business list): DRAFT -> CANCELLED. There is
 * no RECEIVED / POSTED status yet because a GRN does not touch stock until batches and the stock ledger exist.
 * ⚠ The transitions are this task's own rule (Prakalya to confirm); a cancelled GRN never changes again.
 */
public enum GoodsReceiptStatus {
    DRAFT, CANCELLED;

    public boolean canCancel() {
        return this == DRAFT;
    }
}
