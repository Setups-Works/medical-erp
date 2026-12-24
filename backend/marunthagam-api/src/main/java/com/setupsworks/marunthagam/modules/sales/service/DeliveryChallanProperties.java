package com.setupsworks.marunthagam.modules.sales.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Delivery challan limits that are configuration, not code (VALIDATION_AND_BUSINESS_RULES.md). ⚠ 200 lines is mine. lateAfterDays: a challan still packed, or dispatched but not acknowledged, for this many days or more is flagged late on the delivery tracking page (mine, confidence C). */
@ConfigurationProperties("meno.sales.challan")
public record DeliveryChallanProperties(@DefaultValue("200") int maxLines, @DefaultValue("3") int lateAfterDays) {
}
