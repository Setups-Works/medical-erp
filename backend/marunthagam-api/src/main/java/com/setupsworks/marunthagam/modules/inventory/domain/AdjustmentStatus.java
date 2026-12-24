package com.setupsworks.marunthagam.modules.inventory.domain;

/** Lifecycle of a stock adjustment (DATA_MODEL.md): a closed structural set, not a business option list. */
public enum AdjustmentStatus {
    PENDING_APPROVAL, APPROVED, REJECTED, CANCELLED
}
