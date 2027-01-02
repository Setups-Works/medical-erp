package com.setupsworks.marunthagam.modules.inventory.dto.request;

/** Which reorder rows the Low stock list shows. LOW (the default) covers low AND out of stock. */
public enum LowStockView {
    /** On hand at or below the minimum, including nothing on hand. */
    LOW,
    /** Nothing on hand only. */
    OUT,
    /** Every medicine that has a reorder level, healthy ones too. */
    ALL
}
