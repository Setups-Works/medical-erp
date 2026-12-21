package com.setupsworks.meno.modules.sales.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Delivery challan limits that are configuration, not code (VALIDATION_AND_BUSINESS_RULES.md). ⚠ 200 lines is mine. */
@ConfigurationProperties("meno.sales.challan")
public record DeliveryChallanProperties(@DefaultValue("200") int maxLines) {
}
