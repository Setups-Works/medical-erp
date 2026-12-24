package com.setupsworks.marunthagam.modules.reporting.service;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Supplier ledger settings that are configuration, not code (rule 13). {@code ageingBucketsDays}: upper edges, in days
 * past due, of the ageing buckets (30, 60, 90 gives "Not yet due", 1 to 30, 31 to 60, 61 to 90, over 90). {@code
 * maxRangeDays}: longest From-To period one request may ask for. Both are the builder's choice (Prakalya to confirm).
 */
@ConfigurationProperties("meno.party.ledger")
public record SupplierLedgerProperties(
        @DefaultValue({ "30", "60", "90" }) List<Integer> ageingBucketsDays,
        @DefaultValue("1100") int maxRangeDays) {

    public SupplierLedgerProperties {
        if (ageingBucketsDays == null || ageingBucketsDays.isEmpty() || ageingBucketsDays.size() > 10) {
            throw new IllegalArgumentException("meno.party.ledger.ageing-buckets-days needs 1 to 10 values");
        }
        int previous = 0;
        for (Integer d : ageingBucketsDays) {
            if (d == null || d <= previous) {
                throw new IllegalArgumentException("meno.party.ledger.ageing-buckets-days must be positive and strictly increasing");
            }
            previous = d;
        }
        ageingBucketsDays = List.copyOf(ageingBucketsDays);
        if (maxRangeDays < 1 || maxRangeDays > 3660) {
            throw new IllegalArgumentException("meno.party.ledger.max-range-days must be 1 to 3660");
        }
    }
}
