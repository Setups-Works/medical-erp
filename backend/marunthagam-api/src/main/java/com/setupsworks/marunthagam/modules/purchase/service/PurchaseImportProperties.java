package com.setupsworks.marunthagam.modules.purchase.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** {@code meno.purchase.import}: the most item codes one save may carry. */
@ConfigurationProperties("meno.purchase.import")
public record PurchaseImportProperties(@DefaultValue("1000") int maxItems) {
}
