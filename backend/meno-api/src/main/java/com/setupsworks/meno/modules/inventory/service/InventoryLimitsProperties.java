package com.setupsworks.meno.modules.inventory.service;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Inventory lists and limits that are business values, so they live in configuration and not in code (rule 13).
 * {@code expiryWindowsDays}: the cumulative windows (days left, 0..N) of the Expiry dashboard; FEATURES.md INV-05 says
 * 30 / 60 / 90. The API sends the list to the UI, which never hard-codes it. {@code adjustmentMaxLines}: most lines one
 * stock adjustment may carry (the builder's choice, Prakalya to confirm). Both go to the tenant settings when the
 * settings facility can hold them.
 */
@ConfigurationProperties("meno.inventory")
public record InventoryLimitsProperties(
        @DefaultValue({ "30", "60", "90" }) List<Integer> expiryWindowsDays,
        @DefaultValue("100") int adjustmentMaxLines) {

    public InventoryLimitsProperties {
        if (expiryWindowsDays == null || expiryWindowsDays.isEmpty()
                || expiryWindowsDays.stream().anyMatch(d -> d == null || d < 1 || d > 3650)
                || expiryWindowsDays.stream().distinct().count() != expiryWindowsDays.size()) {
            throw new IllegalArgumentException(
                    "meno.inventory.expiry-windows-days: one or more different whole numbers from 1 to 3650");
        }
        if (adjustmentMaxLines < 1 || adjustmentMaxLines > 1000) {
            throw new IllegalArgumentException("meno.inventory.adjustment-max-lines must be 1 to 1000");
        }
        expiryWindowsDays = expiryWindowsDays.stream().sorted().toList();
    }
}
