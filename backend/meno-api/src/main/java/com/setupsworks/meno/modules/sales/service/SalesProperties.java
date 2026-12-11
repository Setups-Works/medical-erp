package com.setupsworks.meno.modules.sales.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Sales limits that are configuration, not code (rule 13). {@code invoiceMaxRangeDays}: the longest period of dates
 * the invoice list accepts (the builder's choice, 366 like the stock movement history; Prakalya to confirm).
 */
@ConfigurationProperties("meno.sales")
public record SalesProperties(@DefaultValue("366") int invoiceMaxRangeDays) {

    public SalesProperties {
        if (invoiceMaxRangeDays < 1 || invoiceMaxRangeDays > 3660) {
            throw new IllegalArgumentException("meno.sales.invoice-max-range-days must be 1 to 3660");
        }
    }
}
