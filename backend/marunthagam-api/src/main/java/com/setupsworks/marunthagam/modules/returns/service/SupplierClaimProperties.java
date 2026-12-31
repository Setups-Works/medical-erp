package com.setupsworks.marunthagam.modules.returns.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Supplier claim limits that are configuration, not code (VALIDATION_AND_BUSINESS_RULES.md). ⚠ 200 lines is mine. */
@ConfigurationProperties("meno.returns.claim")
public record SupplierClaimProperties(@DefaultValue("200") int maxLines) {
}
