package com.setupsworks.meno.modules.sales.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Sales order limits that are configuration, not code (VALIDATION_AND_BUSINESS_RULES.md). ⚠ 200 lines is mine. */
@ConfigurationProperties("meno.sales.order")
public record SalesOrderProperties(@DefaultValue("200") int maxLines) {
}
