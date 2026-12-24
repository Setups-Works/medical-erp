package com.setupsworks.marunthagam.modules.sales.domain;

/**
 * The closed lifecycle of a sales order (a state machine, not a business list): DRAFT -> CONFIRMED -> CANCELLED, or
 * DRAFT -> CANCELLED. Declared in lifecycle order: the Wholesale dashboard counts orders in this order. ⚠ The
 * transitions are this task's own rule (Prakalya to confirm); once CANCELLED an order never changes again, and there is
 * no way back from CONFIRMED to DRAFT. Fulfilment states arrive with billing from an order (WHS-02).
 */
public enum SalesOrderStatus {
    DRAFT("Draft"), CONFIRMED("Confirmed"), CANCELLED("Cancelled");

    private final String label;

    SalesOrderStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public boolean canConfirm() {
        return this == DRAFT;
    }

    public boolean canCancel() {
        return this == DRAFT || this == CONFIRMED;
    }
}
