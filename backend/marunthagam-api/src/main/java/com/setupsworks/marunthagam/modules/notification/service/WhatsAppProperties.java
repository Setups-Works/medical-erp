package com.setupsworks.marunthagam.modules.notification.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * WhatsApp channel. {@code none} (default): off. {@code log}: local development only, the message is written to the log.
 * A real provider (the WhatsApp Business Platform through the business's own account and approved templates) is added
 * here once an account exists, like SMS (INT-02).
 */
@ConfigurationProperties("meno.whatsapp")
public record WhatsAppProperties(@DefaultValue("none") String provider, @DefaultValue("UTILITY") String defaultCategory) {
}
