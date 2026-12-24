package com.setupsworks.marunthagam.modules.developer.service;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.crypto.SensitiveFieldCipher;
import com.setupsworks.marunthagam.common.crypto.SensitiveFieldCipher.Sealed;
import com.setupsworks.marunthagam.common.web.PublicUrlGuard;
import com.setupsworks.marunthagam.modules.developer.repository.WebhookStore;
import com.setupsworks.marunthagam.modules.developer.repository.WebhookStore.Delivery;
import com.setupsworks.marunthagam.modules.developer.repository.WebhookStore.Endpoint;
import com.setupsworks.marunthagam.modules.developer.repository.WebhookStore.EventType;
import com.setupsworks.marunthagam.security.TenantContext;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import tools.jackson.databind.json.JsonMapper;

/**
 * Sends waiting messages, at least once and in no promised order. Body: {@code id} (the same on every try), {@code type},
 * {@code occurredAt}, {@code recordId}, {@code path}. Header {@code X-Meno-Signature: t=<unix seconds>,v1=<hex HMAC-SHA256 of
 * "t.body">}, as for the audit stream. Any 2xx answer means received. Redirects are not followed and the address is checked
 * again before each try.
 */
@Component
public class WebhookDelivery {

    /** The message the "Send a test" button makes; it names no record. */
    static final String TEST = "webhook.test";
    private static final Logger log = LoggerFactory.getLogger(WebhookDelivery.class);

    private final WebhookStore store;
    private final SensitiveFieldCipher cipher;
    private final DeveloperProperties.Webhook properties;
    private final JsonMapper json;
    private final Clock clock;
    private final HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER)
            .connectTimeout(Duration.ofSeconds(5)).build();

    WebhookDelivery(WebhookStore store, SensitiveFieldCipher cipher, DeveloperProperties properties, JsonMapper json,
            Clock clock) {
        this.store = store;
        this.cipher = cipher;
        this.properties = properties.webhook();
        this.json = json;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${meno.developer.webhook.poll-ms:5000}", initialDelayString = "${meno.developer.webhook.poll-ms:5000}")
    void scheduled() {
        try {
            deliverDue();
        } catch (RuntimeException e) {
            log.error("Webhook run failed", e);
        }
    }

    @Scheduled(cron = "${meno.developer.webhook.purge-cron:0 40 2 * * *}", zone = "Asia/Kolkata")
    void purge() {
        int gone = TenantContext.callAsSystem(() -> store.purge(clock.instant().minus(Duration.ofDays(properties.keepDays()))));
        log.info("Removed {} old webhook messages", gone);
    }

    /** One pass over what is due; returns how many messages were received. */
    public int deliverDue() {
        Instant now = clock.instant();
        // Longer than a try can take, so a message is not sent by two servers at the same time.
        Instant lease = now.plus(properties.timeout().multipliedBy(2)).plusSeconds(120);
        List<Delivery> due = TenantContext.callAsSystem(() -> store.claim(now, lease, properties.batchSize()));
        if (due.isEmpty()) {
            return 0;
        }
        Map<String, String> paths = store.eventTypes().stream().collect(Collectors.toMap(EventType::code, EventType::path));
        // Side by side, so one slow program does not hold up the others.
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            AtomicInteger received = new AtomicInteger();
            due.forEach(d -> pool.submit(() -> {
                if (attempt(d, paths.get(d.eventType()))) {
                    received.incrementAndGet();
                }
            }));
            pool.shutdown();
            pool.awaitTermination(2, TimeUnit.MINUTES);
            return received.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return 0;
        }
    }

    private boolean attempt(Delivery d, String path) {
        try {
            return TenantContext.callAs(d.tenantId(), null, () -> send(d, path));
        } catch (RuntimeException e) {
            // The lease runs out and the message is tried again.
            log.warn("Webhook message {} failed unexpectedly: {}", d.id(), e.getClass().getSimpleName());
            return false;
        }
    }

    private boolean send(Delivery d, String path) {
        Endpoint e = store.find(d.tenantId(), d.endpointId()).orElse(null);
        if (e == null || !e.enabled()) {
            return false;
        }
        String problem = PublicUrlGuard.problem(e.url(), properties.allowInsecure());
        if (problem != null) {
            return fail(d, null, "Address refused: " + problem);
        }
        try {
            String body = json.writeValueAsString(body(d, path));
            String stamp = Long.toString(clock.instant().getEpochSecond());
            HttpResponse<Void> answer = http.send(HttpRequest.newBuilder(URI.create(e.url())).timeout(properties.timeout())
                    .header("Content-Type", "application/json").header("User-Agent", "Marunthagam-webhook/1")
                    .header("X-Meno-Event", d.eventType()).header("X-Meno-Delivery", d.id().toString())
                    .header("X-Meno-Signature", "t=" + stamp + ",v1=" + sign(secret(d.tenantId(), e.id()), stamp + "." + body))
                    .POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.discarding());
            if (answer.statusCode() / 100 == 2) {
                store.delivered(d, answer.statusCode(), clock.instant());
                return true;
            }
            return fail(d, answer.statusCode(), "The program answered " + answer.statusCode() + ".");
        } catch (IOException ex) {
            return fail(d, null, "Couldn't reach the program.");
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private boolean fail(Delivery d, Integer answer, String problem) {
        List<Duration> waits = properties.retryAfter();
        Instant now = clock.instant();
        boolean over = d.attempts() >= waits.size() || TEST.equals(d.eventType());
        store.notDelivered(d, answer, problem.length() > 200 ? problem.substring(0, 200) : problem,
                over ? null : now.plus(waits.get(d.attempts())), now);
        if (over && !TEST.equals(d.eventType())) {
            store.countFailure(d.tenantId(), d.endpointId(), properties.stopAfter(),
                    "Switched off after " + properties.stopAfter() + " messages in a row failed.");
        }
        return false;
    }

    private static Map<String, Object> body(Delivery d, String path) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", d.id());
        m.put("type", d.eventType());
        m.put("occurredAt", d.occurredAt().toString());
        m.put("recordId", d.recordId());
        m.put("path", path == null || d.recordId() == null ? null : path.replace("{id}", d.recordId().toString()));
        return m;
    }

    private String secret(UUID tenantId, UUID endpointId) {
        Sealed s = store.secret(tenantId, endpointId);
        return cipher.open(tenantId, endpointId, s.ciphertext(), s.nonce(), s.wrappedKey(), s.keyId());
    }

    static String sign(String secret, String text) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(text.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HmacSHA256 is always available", e);
        }
    }
}
