package com.setupsworks.marunthagam.modules.fieldsales.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * {@code meno.fieldsales.*}: lines of one order, results of one search, how many of a customer's usual medicines and how
 * many medicine names go on the phone, how long the phone may keep them, and how late a visit may be sent.
 */
@ConfigurationProperties("meno.fieldsales")
public record FieldSalesProperties(@DefaultValue("200") int maxLines, @DefaultValue("20") int searchLimit,
        @DefaultValue("60") int usualItems, @DefaultValue("5000") int offlineItems, @DefaultValue("24") int offlineHours,
        @DefaultValue("7") int lateDays) {
}
