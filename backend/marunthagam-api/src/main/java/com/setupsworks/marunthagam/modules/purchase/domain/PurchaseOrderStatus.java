package com.setupsworks.marunthagam.modules.purchase.domain;

/**
 * The closed lifecycle of a purchase order (a state machine, not a business list): DRAFT -> ISSUED -> CANCELLED, or
 * DRAFT -> CANCELLED. ⚠ The transitions are this task's own rule (Prakalya to confirm); once CANCELLED an order never
 * changes again, and there is no way back from ISSUED to DRAFT.
 */
public enum PurchaseOrderStatus {
    DRAFT, ISSUED, CANCELLED;

    /** Only a draft may be changed: what was issued to the supplier stays as sent. */
    public boolean canEdit() {
        return this == DRAFT;
    }

    public boolean canIssue() {
        return this == DRAFT;
    }

    public boolean canCancel() {
        return this == DRAFT || this == ISSUED;
    }
}
