package com.setupsworks.meno.modules.notification.service;

import java.util.Locale;

import com.setupsworks.meno.modules.notification.api.WhatsAppSender;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Service;

/** Picks the WhatsApp channel from {@code meno.whatsapp.provider}: {@code none} or the local-only {@code log}. */
@Service
@EnableConfigurationProperties(WhatsAppProperties.class)
class ConfiguredWhatsAppSender implements WhatsAppSender {

    private static final Logger log = LoggerFactory.getLogger(ConfiguredWhatsAppSender.class);

    private final String provider;

    ConfiguredWhatsAppSender(WhatsAppProperties properties) {
        this.provider = properties.provider().trim().toLowerCase(Locale.ROOT);
        if (!provider.equals("none") && !provider.equals("log")) {
            throw new IllegalStateException("meno.whatsapp.provider must be none or log (got '" + provider + "')");
        }
    }

    @Override
    public boolean enabled() {
        return !provider.equals("none");
    }

    @Override
    public void send(OutgoingWhatsApp message) {
        if (!enabled()) {
            log.warn("WhatsApp message to {} not sent: meno.whatsapp.provider is none", masked(message.to()));
            return;
        }
        log.info("[local WhatsApp] to {} ({}): {}", masked(message.to()), message.template(), message.logText());
    }

    private static String masked(String to) {
        return to == null || to.length() < 4 ? "?" : "******" + to.substring(to.length() - 4);
    }
}
