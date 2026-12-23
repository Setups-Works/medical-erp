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

    private final WhatsAppUsageService usage;

    ConfiguredWhatsAppSender(WhatsAppProperties properties, WhatsAppUsageService usage) {
        this.usage = usage;
        this.provider = properties.provider().trim().toLowerCase(Locale.ROOT);
        if (!provider.equals("none") && !provider.equals("log")) {
            throw new IllegalStateException("meno.whatsapp.provider must be none or log (got '" + provider + "')");
        }
    }

    private WhatsAppCloudService cloud;

    @org.springframework.beans.factory.annotation.Autowired
    void setCloud(WhatsAppCloudService cloud) {
        this.cloud = cloud;
    }

    /** A business's own connection comes first; otherwise the server's local provider. */
    @Override
    public boolean enabled() {
        return !provider.equals("none") || (cloud != null
                && com.setupsworks.meno.security.TenantContext.tenantId().map(cloud::connected).orElse(false));
    }

    private java.util.List<com.setupsworks.meno.modules.notification.api.OutboundPolicy> policies = java.util.List.of();

    @org.springframework.beans.factory.annotation.Autowired
    void setPolicies(java.util.List<com.setupsworks.meno.modules.notification.api.OutboundPolicy> policies) {
        this.policies = policies;
    }

    /** PLT-38: a practice copy sends nothing. */
    private boolean blocked() {
        return com.setupsworks.meno.security.TenantContext.tenantId()
                .map(t -> policies.stream().anyMatch(p -> p.blocked(t))).orElse(false);
    }

    @Override
    public void send(OutgoingWhatsApp message) {
        if (blocked()) {
            return;
        }
        if (!enabled()) {
            log.warn("WhatsApp message to {} not sent: meno.whatsapp.provider is none", masked(message.to()));
            return;
        }
        // The month's cap may refuse it (recorded as BLOCKED); a message that goes is recorded with its category and cost (NTF-08).
        WhatsAppUsageService.Decision decision = usage.admit(message);
        if (!decision.allowed()) {
            log.warn("WhatsApp message to {} not sent: the monthly cap was reached", masked(message.to()));
            return;
        }
        try {
            var tenant = com.setupsworks.meno.security.TenantContext.tenantId().orElse(null);
            var connection = cloud == null || tenant == null ? java.util.Optional.<WhatsAppCloudService.Connection>empty()
                    : cloud.connection(tenant).filter(WhatsAppCloudService.Connection::enabled);
            if (connection.isPresent()) {
                cloud.send(tenant, connection.get(), message.to(), message.template(), message.parameters());
            } else {
                log.info("[local WhatsApp] to {} ({}): {}", masked(message.to()), message.template(), message.logText());
            }
            usage.record(message, decision, true, null);
        } catch (RuntimeException e) {
            usage.record(message, decision, false, "The provider could not send it.");
            throw e;
        }
    }

    private static String masked(String to) {
        return to == null || to.length() < 4 ? "?" : "******" + to.substring(to.length() - 4);
    }
}
