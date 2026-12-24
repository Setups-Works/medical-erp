package com.setupsworks.marunthagam.modules.notification.service;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import com.setupsworks.marunthagam.modules.notification.api.SmsSender;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

/**
 * Picks the SMS channel from {@code meno.sms.provider}: {@code none}, {@code log} (local only: prints the text, which holds a one-time code) or {@code http} (a gateway reached with a JSON
 * POST and a bearer key). Unknown providers, and {@code http} without a url and key, fail start-up rather than silently dropping messages.
 */
@Service
class ConfiguredSmsSender implements SmsSender {

    private static final Logger log = LoggerFactory.getLogger(ConfiguredSmsSender.class);

    private final String provider;
    private final SmsProperties.Http http;
    private final JsonMapper json;
    private final HttpClient client;

    ConfiguredSmsSender(SmsProperties properties, JsonMapper json) {
        this.provider = properties.provider().trim().toLowerCase(Locale.ROOT);
        this.http = properties.http();
        this.json = json;
        if (!provider.equals("none") && !provider.equals("log") && !provider.equals("http")) {
            throw new IllegalStateException("meno.sms.provider must be none, log or http (got '" + provider + "')");
        }
        if (provider.equals("http") && (http.url().isBlank() || http.apiKey().isBlank())) {
            throw new IllegalStateException("meno.sms.provider=http needs meno.sms.http.url and meno.sms.http.api-key");
        }
        this.client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(Math.max(1, http.timeoutSeconds()))).build();
    }

    @Override
    public boolean enabled() {
        return !provider.equals("none");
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
    public void send(OutgoingSms sms) {
        if (blocked()) {
            return;
        }
        if (!enabled()) {
            log.warn("SMS to {} not sent: meno.sms.provider is none", masked(sms.to()));
            return;
        }
        if (provider.equals("log")) {
            log.info("[local SMS] to {}: {}", masked(sms.to()), sms.logText());
            return;
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("to", sms.to());
        body.put("message", sms.text());
        body.put("senderId", sms.senderId());
        body.put("entityId", sms.entityId());
        body.put("templateId", sms.templateId());
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(http.url())).timeout(Duration.ofSeconds(Math.max(1, http.timeoutSeconds()))).header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + http.apiKey()).POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))).build();
            HttpResponse<Void> response = client.send(request, HttpResponse.BodyHandlers.discarding());
            if (response.statusCode() / 100 != 2) {
                throw new IllegalStateException("The SMS gateway answered " + response.statusCode() + ".");
            }
        } catch (IOException e) {
            throw new IllegalStateException("The SMS gateway could not be reached.", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("The SMS was interrupted.", e);
        }
    }

    private static String masked(String to) {
        return to == null || to.length() < 4 ? "?" : "******" + to.substring(to.length() - 4);
    }
}
