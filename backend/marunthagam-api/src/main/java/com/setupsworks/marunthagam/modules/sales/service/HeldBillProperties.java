package com.setupsworks.marunthagam.modules.sales.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Held bill limits that are configuration, not code (VALIDATION_AND_BUSINESS_RULES.md). Both numbers are the builder's
 * (Prakalya to confirm): 100 lines on one held bill, 50 open held bills at one branch.
 */
@ConfigurationProperties("meno.sales")
public record HeldBillProperties(@DefaultValue("100") int heldMaxLines, @DefaultValue("50") int heldMaxOpen) {
}
