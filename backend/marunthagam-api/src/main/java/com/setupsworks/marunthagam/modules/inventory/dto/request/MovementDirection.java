package com.setupsworks.marunthagam.modules.inventory.dto.request;

/** Filter of the movement history by the sign of {@code qty_change}: IN adds stock, OUT removes it, ALL is both. */
public enum MovementDirection {
    IN, OUT, ALL
}
