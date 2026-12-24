package com.setupsworks.marunthagam.modules.hospital.domain;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** How far a ward indent has been issued, from the lines of the bills made for it (INT-14). */
public final class IndentProgress {

    private IndentProgress() {
    }

    public record Quantity(UUID itemId, BigDecimal qty) {
    }

    /** ISSUED when every asked line is covered; a line without a medicine id can only be closed by a person. */
    public static String status(List<Quantity> asked, List<Quantity> billed) {
        if (billed.isEmpty()) {
            return "OPEN";
        }
        Map<UUID, BigDecimal> left = new HashMap<>();
        billed.forEach(b -> left.merge(b.itemId(), b.qty(), BigDecimal::add));
        for (Quantity a : asked) {
            BigDecimal have = a.itemId() == null ? BigDecimal.ZERO : left.getOrDefault(a.itemId(), BigDecimal.ZERO);
            if (have.compareTo(a.qty()) < 0) {
                return "PARTIAL";
            }
            left.put(a.itemId(), have.subtract(a.qty()));
        }
        return "ISSUED";
    }
}
