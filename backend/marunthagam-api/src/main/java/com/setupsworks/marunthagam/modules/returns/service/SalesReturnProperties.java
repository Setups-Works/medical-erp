package com.setupsworks.marunthagam.modules.returns.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Sales return limits that are configuration, not code. The values are the builder's, Prakalya to confirm.
 * {@code noBillSchedules}: the drug schedules a return without the bill accepts (R-42). */
@ConfigurationProperties("meno.returns.sales")
public record SalesReturnProperties(@DefaultValue("200") int maxLines, @DefaultValue("20") int invoiceSearchLimit,
        @DefaultValue("OTC") java.util.Set<String> noBillSchedules) {
}
