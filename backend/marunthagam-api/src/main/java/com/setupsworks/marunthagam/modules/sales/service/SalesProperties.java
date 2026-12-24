package com.setupsworks.marunthagam.modules.sales.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Sales limits that are configuration, not code (rule 13). {@code invoiceMaxRangeDays}: the longest period of dates
 * the invoice list accepts (the builder's choice, 366 like the stock movement history; Prakalya to confirm).
 * {@code dashboardTopItems}: how many medicines the Retail dashboard's top sellers tile lists.
 */
@ConfigurationProperties("meno.sales")
public record SalesProperties(@DefaultValue("366") int invoiceMaxRangeDays,
        @DefaultValue("5") int dashboardTopItems) {

    public SalesProperties {
        if (dashboardTopItems < 1 || dashboardTopItems > 50) {
            throw new IllegalArgumentException("meno.sales.dashboard-top-items must be 1 to 50");
        }
        if (invoiceMaxRangeDays < 1 || invoiceMaxRangeDays > 3660) {
            throw new IllegalArgumentException("meno.sales.invoice-max-range-days must be 1 to 3660");
        }
    }
}
