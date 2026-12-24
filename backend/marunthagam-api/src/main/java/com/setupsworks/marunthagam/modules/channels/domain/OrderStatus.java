package com.setupsworks.marunthagam.modules.channels.domain;

import java.util.List;
import java.util.Map;

/** NEW → ACCEPTED (draft bill at the counter) → READY → DISPATCHED → COMPLETED; REJECTED or CANCELLED end it. */
public final class OrderStatus {

    private static final Map<String, List<String>> NEXT = Map.of(
            "ACCEPTED", List.of("READY", "COMPLETED", "CANCELLED"),
            "READY", List.of("DISPATCHED", "COMPLETED", "CANCELLED"),
            "DISPATCHED", List.of("COMPLETED", "CANCELLED"));

    private OrderStatus() {
    }

    /** The steps staff may take by hand from {@code status}; accepting and rejecting are their own actions. */
    public static List<String> next(String status) {
        return NEXT.getOrDefault(status, List.of());
    }
}
