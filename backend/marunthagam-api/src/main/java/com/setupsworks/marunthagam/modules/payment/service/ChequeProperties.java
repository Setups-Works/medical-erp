package com.setupsworks.marunthagam.modules.payment.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** Cheque management limits that are configuration, not code (ACC-16). ⚠ All mine, confidence C (RESEARCHED_ANSWERS.md). */
@ConfigurationProperties("meno.payment.cheque")
public record ChequeProperties(@DefaultValue("200") int maxLeaves, @DefaultValue("365") int maxPostDatedDays, @DefaultValue("999999999.99") String maxAmount) {
}
