package com.setupsworks.marunthagam.modules.reporting.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Customer history settings that are configuration, not code (rule 13). {@code refillWindowMonths}: how far back the
 * refill pattern looks (12). {@code refillMinPurchases}: purchase dates a medicine needs before it is listed (2, never
 * below 2: one purchase has no gap). {@code refillTop}: most medicines listed (10). All are the builder's choice
 * (Prakalya to confirm).
 */
@ConfigurationProperties("meno.crm.history")
public record CustomerHistoryProperties(
        @DefaultValue("12") int refillWindowMonths,
        @DefaultValue("2") int refillMinPurchases,
        @DefaultValue("10") int refillTop) {

    public CustomerHistoryProperties {
        if (refillWindowMonths < 1 || refillWindowMonths > 60) {
            throw new IllegalArgumentException("meno.crm.history.refill-window-months must be 1 to 60");
        }
        if (refillMinPurchases < 2 || refillMinPurchases > 50) {
            throw new IllegalArgumentException("meno.crm.history.refill-min-purchases must be 2 to 50");
        }
        if (refillTop < 1 || refillTop > 50) {
            throw new IllegalArgumentException("meno.crm.history.refill-top must be 1 to 50");
        }
    }
}
