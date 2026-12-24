package com.setupsworks.marunthagam.modules.notification.service;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The whatsapp-gateway service that holds linked phones (ADR-0032). Off (no address or secret) unless the server's
 * owner sets it up. The secret is shared by both sides and is at least 32 characters.
 */
@ConfigurationProperties("meno.whatsapp.gateway")
public record WhatsAppGatewayProperties(@DefaultValue("") String url, @DefaultValue("") String secret,
        @DefaultValue("200") int defaultDailyLimit, @DefaultValue("1000") int maxDailyLimit) {

    public boolean configured() {
        return !url.isBlank() && secret.length() >= 32;
    }
}
