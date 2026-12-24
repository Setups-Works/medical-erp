package com.setupsworks.marunthagam.modules.notification.service;

import java.util.Locale;

import com.setupsworks.marunthagam.modules.notification.api.WhatsAppSender;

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
    private final String countryCode;

    ConfiguredWhatsAppSender(WhatsAppProperties properties, WhatsAppUsageService usage,
            @org.springframework.beans.factory.annotation.Value("${meno.whatsapp.default-country-code:91}") String countryCode) {
        this.countryCode = countryCode;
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

    private WhatsAppLinkedDeviceService linked;

    @org.springframework.beans.factory.annotation.Autowired
    void setLinked(WhatsAppLinkedDeviceService linked) {
        this.linked = linked;
    }

    /** The business's linked phone when it chose that way, else null. */
    private java.util.UUID linkedTenant() {
        return linked == null ? null : com.setupsworks.marunthagam.security.TenantContext.tenantId()
                .filter(t -> WhatsAppLinkedDeviceService.LINKED_DEVICE.equals(linked.provider(t))).orElse(null);
    }

    /** A business's own connection comes first; otherwise the server's local provider. */
    @Override
    public boolean enabled() {
        var phone = linkedTenant();
        if (phone != null) {
            // Never fall back to another way: the business chose this one.
            return linked.ready(phone);
        }
        return !provider.equals("none") || (cloud != null
                && com.setupsworks.marunthagam.security.TenantContext.tenantId().map(cloud::connected).orElse(false));
    }

    private java.util.List<com.setupsworks.marunthagam.modules.notification.api.OutboundPolicy> policies = java.util.List.of();

    @org.springframework.beans.factory.annotation.Autowired
    void setPolicies(java.util.List<com.setupsworks.marunthagam.modules.notification.api.OutboundPolicy> policies) {
        this.policies = policies;
    }

    /** PLT-38: a practice copy sends nothing. */
    private boolean blocked() {
        return com.setupsworks.marunthagam.security.TenantContext.tenantId()
                .map(t -> policies.stream().anyMatch(p -> p.blocked(t))).orElse(false);
    }

    @Override
    public void send(OutgoingWhatsApp message) {
        if (blocked()) {
            return;
        }
        if (!enabled()) {
            log.warn("WhatsApp message to {} not sent: WhatsApp is not connected", masked(message.to()));
            return;
        }
        // The month's cap may refuse it (recorded as BLOCKED); a message that goes is recorded with its category and cost (NTF-08).
        WhatsAppUsageService.Decision decision = usage.admit(message);
        if (!decision.allowed()) {
            log.warn("WhatsApp message to {} not sent: the monthly cap was reached", masked(message.to()));
            return;
        }
        var phone = linkedTenant();
        if (phone != null) {
            sendLinked(phone, message, decision);
            return;
        }
        try {
            var tenant = com.setupsworks.marunthagam.security.TenantContext.tenantId().orElse(null);
            var connection = cloud == null || tenant == null ? java.util.Optional.<WhatsAppCloudService.Connection>empty()
                    : cloud.connection(tenant).filter(WhatsAppCloudService.Connection::enabled);
            if (connection.isPresent()) {
                cloud.send(tenant, connection.get(), message.to(), message.template(), message.parameters(),
                        message.document());
            } else {
                log.info("[local WhatsApp] to {} ({}): {}", masked(message.to()), message.template(), message.logText());
            }
            usage.record(message, decision, true, null);
        } catch (RuntimeException e) {
            usage.record(message, decision, false, "The provider could not send it.");
            throw e;
        }
    }

    /** No Meta charge on a linked phone; the business's own daily limit protects the number. */
    private void sendLinked(java.util.UUID tenant, OutgoingWhatsApp message, WhatsAppUsageService.Decision decision) {
        var free = new WhatsAppUsageService.Decision(true, decision.category(), java.math.BigDecimal.ZERO);
        var device = linked.device(tenant).orElseThrow();
        if (usage.sentToday(tenant) >= device.dailyLimit()) {
            usage.blocked(message, free, "The linked phone's daily limit was reached.");
            log.warn("WhatsApp message to {} not sent: the daily limit was reached", masked(message.to()));
            return;
        }
        String body = usage.templateBody(tenant, message.template()).orElse(null);
        if (body == null) {
            usage.record(message, free, false, "Write the message text for this template first.");
            throw new com.setupsworks.marunthagam.common.error.MarunthagamException(org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY,
                    "WHATSAPP_TEMPLATE_TEXT_MISSING", "Write the message text for the template " + message.template() + " first.");
        }
        try {
            linked.send(tenant, device, international(message.to()), message.template(),
                    WhatsAppLinkedDeviceService.render(body, message.parameters(), message.logText()), message.document());
            usage.record(message, free, true, null);
        } catch (RuntimeException e) {
            usage.record(message, free, false, "The linked phone could not send it.");
            throw e;
        }
    }

    private String international(String to) {
        String digits = to.replaceAll("[^0-9]", "");
        return digits.length() == 10 ? countryCode + digits : digits;
    }

    private static String masked(String to) {
        return to == null || to.length() < 4 ? "?" : "******" + to.substring(to.length() - 4);
    }
}
