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
 * Picks the SMS channel from {@code meno.sms.provider}: {@code none}, {@code log} (local only: prints the text, which holds a one-time code) {@code http} (a gateway reached with a JSON
 * POST and a bearer key) or {@code fast2sms} (Fast2SMS, DLT manual route: only registered text, with its header, entity id and template id). Unknown providers, {@code http} without a url and key, and {@code fast2sms} without a key, fail start-up rather than silently dropping messages.
 */
@Service
class ConfiguredSmsSender implements SmsSender {

    private static final Logger log = LoggerFactory.getLogger(ConfiguredSmsSender.class);

    private final String provider;
    private final SmsProperties.Http http;
    private final SmsProperties.Fast2Sms fast2sms;
    private final SmsProperties.Platform platform;
    private final JsonMapper json;
    private final HttpClient client;

    ConfiguredSmsSender(SmsProperties properties, JsonMapper json) {
        this.provider = properties.provider().trim().toLowerCase(Locale.ROOT);
        this.http = properties.http();
        this.fast2sms = properties.fast2sms();
        this.platform = properties.platform();
        this.json = json;
        if (!provider.equals("none") && !provider.equals("log") && !provider.equals("http") && !provider.equals("fast2sms")) {
            throw new IllegalStateException("meno.sms.provider must be none, log, http or fast2sms (got '" + provider + "')");
        }
        if (provider.equals("http") && (http.url().isBlank() || http.apiKey().isBlank())) {
            throw new IllegalStateException("meno.sms.provider=http needs meno.sms.http.url and meno.sms.http.api-key");
        }
        if (provider.equals("fast2sms") && fast2sms.apiKey().isBlank()) {
            throw new IllegalStateException("meno.sms.provider=fast2sms needs meno.sms.fast2sms.api-key");
        }
        this.client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(Math.max(1, http.timeoutSeconds()))).build();
    }

    @Override
    public boolean enabled() {
        return !provider.equals("none");
    }

    @Override
    public boolean ready(String kind) {
        return enabled() && (!provider.equals("fast2sms")
                || (!platform.senderId().isBlank() && !platform.entityId().isBlank() && !platform.template(kind).isBlank()));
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
        if (provider.equals("fast2sms")) {
            fast2sms(sms);
            return;
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("to", sms.to());
        body.put("message", sms.text());
        body.put("senderId", sms.senderId());
        body.put("entityId", sms.entityId());
        body.put("templateId", sms.templateId());
        HttpResponse<String> response = post(http.url(), "Bearer " + http.apiKey(), http.timeoutSeconds(), body);
        if (response.statusCode() / 100 != 2) {
            throw new IllegalStateException("The SMS gateway answered " + response.statusCode() + ".");
        }
    }

    /**
     * Fast2SMS "DLT manual" (docs.fast2sms.com/reference/dlt-manual-single): POST with the key in Authorization. A message that is
     * accepted answers 200 with {@code return: true}; everything else is a refusal, and its {@code message} says why.
     */
    private void fast2sms(OutgoingSms sms) {
        boolean own = sms.templateId() == null;
        String senderId = own ? platform.senderId() : sms.senderId();
        String entityId = own ? platform.entityId() : sms.entityId();
        String templateId = own ? platform.template(sms.kind()) : sms.templateId();
        if (blank(senderId) || blank(entityId) || blank(templateId)) {
            throw new IllegalStateException("This message has no registered DLT template, so it can't be sent by SMS.");
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("route", "dlt_manual");
        body.put("sender_id", senderId);
        body.put("entity_id", entityId);
        body.put("template_id", templateId);
        body.put("message", sms.text());
        // A ten-digit Indian mobile, without the country code.
        body.put("numbers", sms.to().replaceFirst("^\\+91", ""));
        HttpResponse<String> response = post(fast2sms.url(), fast2sms.apiKey(), fast2sms.timeoutSeconds(), body);
        String why = "no reason given";
        try {
            var answer = json.readTree(response.body());
            if (response.statusCode() / 100 == 2 && answer.path("return").asBoolean(false)) {
                return;
            }
            var message = answer.path("message");
            why = message.isArray() ? message.path(0).asString("") : message.asString("");
        } catch (RuntimeException e) {
            // Not JSON: the status alone is the reason.
        }
        // The reason is kept in the business's log, so it must not carry the number or the text back.
        why = why.replaceAll("[0-9]{4,}", "…").replaceAll("\\p{Cntrl}", " ").strip();
        throw new IllegalStateException("The SMS provider refused the message (" + response.statusCode() + "): " + (why.length() > 120 ? why.substring(0, 120) : why));
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }

    private HttpResponse<String> post(String url, String authorization, int timeoutSeconds, Map<String, Object> body) {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(Math.max(1, timeoutSeconds))).header("Content-Type", "application/json")
                    .header("Authorization", authorization).POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body))).build();
            return client.send(request, HttpResponse.BodyHandlers.ofString());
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
