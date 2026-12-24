package com.setupsworks.marunthagam.modules.audit.service;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.web.PublicUrlGuard;
import com.setupsworks.marunthagam.modules.audit.repository.AuditChainStore;
import com.setupsworks.marunthagam.modules.audit.repository.AuditChainStore.ChainedRow;
import com.setupsworks.marunthagam.modules.audit.repository.AuditStreamStore;
import com.setupsworks.marunthagam.modules.audit.repository.AuditStreamStore.Endpoint;
import com.setupsworks.marunthagam.security.TenantContext;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Posts new audit entries to each business's endpoints (ADM-18), in chain order, at least once. A batch is one JSON
 * body signed with the endpoint's secret: header {@code X-Meno-Signature: t=<unix seconds>,v1=<hex HMAC-SHA256 of
 * "t.body">}; the receiver rejects old timestamps and treats {@code number} as the entry's key (a repeat is the same
 * entry). Failures back off (30 s doubling to 1 h); after {@value #MAX_FAILURES} in a row the endpoint is switched
 * off. Redirects are never followed; the address is checked again before every delivery.
 */
@Component
public class AuditStreamDelivery {

    static final int MAX_FAILURES = 25;
    private static final Logger log = LoggerFactory.getLogger(AuditStreamDelivery.class);
    private static final TypeReference<Map<String, Object>> MAP = new TypeReference<>() { };
    private static final Duration LEASE = Duration.ofMinutes(2);

    private final AuditStreamStore endpoints;
    private final AuditChainStore chain;
    private final AuditStreamService streams;
    private final JsonMapper json;
    private final Clock clock;
    private final HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER)
            .connectTimeout(Duration.ofSeconds(5)).build();
    private final int batchSize;

    AuditStreamDelivery(AuditStreamStore endpoints, AuditChainStore chain, AuditStreamService streams,
            JsonMapper json, Clock clock, @Value("${meno.audit.stream.batch-size:100}") int batchSize) {
        this.endpoints = endpoints;
        this.chain = chain;
        this.streams = streams;
        this.json = json;
        this.clock = clock;
        this.batchSize = batchSize;
    }

    @Scheduled(fixedDelayString = "${meno.audit.stream.poll-ms:15000}", initialDelayString = "${meno.audit.stream.poll-ms:15000}")
    void scheduled() {
        try {
            deliverDue();
        } catch (RuntimeException e) {
            log.error("Audit stream delivery run failed", e);
        }
    }

    /** One pass over every due endpoint; returns the number of entries delivered. */
    public int deliverDue() {
        Instant now = clock.instant();
        List<Endpoint> due = TenantContext.callAsSystem(() -> endpoints.due(now, 50));
        int delivered = 0;
        for (Endpoint e : due) {
            try {
                delivered += TenantContext.callAs(e.tenantId(), null, () -> deliver(e, now));
            } catch (RuntimeException ex) {
                log.warn("Audit stream {} failed unexpectedly: {}", e.id(), ex.getClass().getSimpleName());
            }
        }
        return delivered;
    }

    private int deliver(Endpoint e, Instant now) {
        if (!endpoints.claim(e.tenantId(), e.id(), now, now.plus(LEASE))) {
            return 0;
        }
        List<ChainedRow> rows = chain.after(e.tenantId(), e.lastSeq(), batchSize);
        if (rows.isEmpty()) {
            endpoints.release(e.tenantId(), e.id(), now);
            return 0;
        }
        String problem = PublicUrlGuard.problem(e.url(), streams.allowInsecure());
        if (problem != null) {
            return fail(e, now, "Address refused: " + problem);
        }
        try {
            String body = json.writeValueAsString(batch(e, rows, now));
            String stamp = Long.toString(now.getEpochSecond());
            String signature = AuditKeys.hex(AuditKeys.hmac(streams.secretBytes(e), stamp + "." + body));
            HttpResponse<Void> response = http.send(HttpRequest.newBuilder(URI.create(e.url()))
                    .timeout(Duration.ofSeconds(10)).header("Content-Type", "application/json")
                    .header("User-Agent", "Marunthagam-audit-stream/1")
                    .header("X-Meno-Signature", "t=" + stamp + ",v1=" + signature)
                    .POST(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.discarding());
            if (response.statusCode() / 100 == 2) {
                long last = rows.get(rows.size() - 1).seq();
                // More waiting? Come back at once; otherwise the normal poll finds it.
                endpoints.delivered(e.tenantId(), e.id(), last, now, "Delivered up to entry " + last);
                return rows.size();
            }
            return fail(e, now, "The receiver answered " + response.statusCode() + ".");
        } catch (IOException ex) {
            return fail(e, now, "Couldn't reach the receiver.");
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return fail(e, now, "Interrupted.");
        }
    }

    private int fail(Endpoint e, Instant now, String status) {
        int failures = e.failures() + 1;
        long seconds = Math.min(3600, 30L << Math.min(failures - 1, 7));
        boolean stop = failures >= MAX_FAILURES;
        endpoints.failed(e.tenantId(), e.id(), failures, now.plusSeconds(seconds),
                stop ? "Stopped after " + failures + " failed attempts. " + status : status, stop);
        return 0;
    }

    private Map<String, Object> batch(Endpoint e, List<ChainedRow> rows, Instant now) {
        List<Map<String, Object>> events = new ArrayList<>();
        for (ChainedRow r : rows) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("number", r.seq());
            m.put("id", r.id());
            m.put("at", r.at().toString());
            m.put("userId", r.userId());
            m.put("action", r.action());
            m.put("entityType", r.entityType());
            m.put("entityId", r.entityId());
            m.put("summary", r.summary());
            m.put("before", r.before() == null ? null : json.readValue(r.before(), MAP));
            m.put("after", r.after() == null ? null : json.readValue(r.after(), MAP));
            m.put("ip", r.ip());
            m.put("hash", AuditKeys.hex(r.hash()));
            events.add(m);
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("type", "audit.entries");
        body.put("streamId", e.id());
        body.put("sentAt", now.toString());
        body.put("events", events);
        return body;
    }
}
