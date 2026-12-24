package com.setupsworks.marunthagam.modules.inventory.service;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Stock aging (INV-16). Builder's choices, confidence C (RESEARCHED_ANSWERS.md): the bucket edges are configuration, not code.
 * Inward buckets are by days since the batch came in (0 to the first edge, then up to each next edge, then beyond the last);
 * expiry buckets are by days left to expiry, with an Expired bucket first.
 */
@Validated
@ConfigurationProperties("meno.inventory.aging")
public record AgingProperties(@DefaultValue({ "30", "60", "90", "180", "365" }) List<Integer> inwardBucketsDays, @DefaultValue({ "30", "60", "90", "180" }) List<Integer> expiryBucketsDays) {

    public AgingProperties {
        check(inwardBucketsDays);
        check(expiryBucketsDays);
    }

    private static void check(List<Integer> edges) {
        if (edges.isEmpty() || edges.size() > 10) {
            throw new IllegalArgumentException("meno.inventory.aging: give 1 to 10 bucket edges");
        }
        int last = 0;
        for (int e : edges) {
            if (e <= last || e > 3650) {
                throw new IllegalArgumentException("meno.inventory.aging: edges must rise and stay within 1 to 3650 days");
            }
            last = e;
        }
    }
}
