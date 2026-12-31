package com.setupsworks.marunthagam.modules.purchase.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Purchase order limits that are configuration, not code (VALIDATION_AND_BUSINESS_RULES.md). ⚠ 200 lines is mine. */
@ConfigurationProperties("meno.purchase.order")
public record PurchaseOrderProperties(@DefaultValue("200") int maxLines) {
}
