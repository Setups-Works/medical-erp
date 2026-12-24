package com.setupsworks.marunthagam.modules.returns.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Return inspection limit that is configuration, not code (VALIDATION_AND_BUSINESS_RULES.md). The note length is
 * mine (Prakalya to confirm); the database CHECK allows 200, so a larger value here would be refused by PostgreSQL.
 */
@ConfigurationProperties("meno.returns.inspection")
public record ReturnInspectionProperties(@DefaultValue("200") int noteMaxLength) {
}
