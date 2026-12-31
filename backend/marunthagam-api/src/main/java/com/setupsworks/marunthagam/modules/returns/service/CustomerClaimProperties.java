package com.setupsworks.marunthagam.modules.returns.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Customer claim limits that are configuration, not code (VALIDATION_AND_BUSINESS_RULES.md). ⚠ 200 lines is mine. */
@ConfigurationProperties("meno.returns.customer-claim")
public record CustomerClaimProperties(@DefaultValue("200") int maxLines) {
}
