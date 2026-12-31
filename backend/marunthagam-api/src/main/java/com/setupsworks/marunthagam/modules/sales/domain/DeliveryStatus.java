package com.setupsworks.marunthagam.modules.sales.domain;

import java.util.Set;

/** How a home delivery stands, and what it may become next. */
public enum DeliveryStatus {
    NEW, ASSIGNED, OUT, DELIVERED, FAILED, CANCELLED;

    public Set<DeliveryStatus> next() {
        return switch (this) {
            case NEW -> Set.of(ASSIGNED, CANCELLED);
            case ASSIGNED -> Set.of(ASSIGNED, OUT, CANCELLED);
            case OUT -> Set.of(DELIVERED, FAILED);
            case FAILED -> Set.of(ASSIGNED, CANCELLED);
            case DELIVERED, CANCELLED -> Set.of();
        };
    }

    public boolean finished() {
        return this == DELIVERED || this == CANCELLED;
    }
}
