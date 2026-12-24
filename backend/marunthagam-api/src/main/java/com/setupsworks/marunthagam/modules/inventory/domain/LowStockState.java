package com.setupsworks.marunthagam.modules.inventory.domain;

/** OUT: nothing on hand. LOW: some on hand but at or below the minimum. OK: above the minimum (only seen with view ALL). */
public enum LowStockState {
    OUT, LOW, OK
}
