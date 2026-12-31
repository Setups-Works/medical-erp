package com.setupsworks.marunthagam.modules.purchase.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** {@code meno.purchase.offers}: the lines of one price list, and how many days it counts when no end date is given. */
@ConfigurationProperties("meno.purchase.offers")
public record SupplierOfferProperties(@DefaultValue("5000") int maxLines, @DefaultValue("7") int validDays) {
}
