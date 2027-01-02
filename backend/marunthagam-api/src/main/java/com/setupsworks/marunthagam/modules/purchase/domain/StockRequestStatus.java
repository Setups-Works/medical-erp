package com.setupsworks.marunthagam.modules.purchase.domain;

/** A customer waits (OPEN), is told the medicine arrived (NOTIFIED), then collects it or no longer wants it. */
public enum StockRequestStatus {
    OPEN, NOTIFIED, FULFILLED, CANCELLED;

    public boolean isClosed() {
        return this == FULFILLED || this == CANCELLED;
    }
}
