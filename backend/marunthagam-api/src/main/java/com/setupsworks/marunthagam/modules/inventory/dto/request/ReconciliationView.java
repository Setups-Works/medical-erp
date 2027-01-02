package com.setupsworks.marunthagam.modules.inventory.dto.request;

/** DRIFT (default) lists only batches whose balance differs from their ledger; ALL lists every batch checked. */
public enum ReconciliationView {
    DRIFT, ALL
}
