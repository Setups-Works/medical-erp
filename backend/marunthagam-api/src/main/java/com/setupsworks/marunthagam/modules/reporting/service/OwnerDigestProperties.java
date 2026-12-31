package com.setupsworks.marunthagam.modules.reporting.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Owner digest (NTF-07; rule 13: configuration). The WhatsApp template must exist and be approved in the business's account: its numbered placeholders are the date, then one value per chosen section in order.
 * Builder's choice, confidence C: at most 20 businesses per scheduler pass, the label before amounts is "Rs".
 */
@ConfigurationProperties("meno.reporting.owner-digest")
public record OwnerDigestProperties(@DefaultValue("owner_daily_digest") String whatsappTemplate, @DefaultValue("Rs") String currencyLabel, @DefaultValue("20") int perPass, @DefaultValue("25") int pageSize,
        @DefaultValue("0 */10 * * * *") String cron) {

    public OwnerDigestProperties {
        if (whatsappTemplate.isBlank() || perPass < 1 || pageSize < 1) {
            throw new IllegalArgumentException("meno.reporting.owner-digest: template, perPass and pageSize must be set");
        }
    }
}
