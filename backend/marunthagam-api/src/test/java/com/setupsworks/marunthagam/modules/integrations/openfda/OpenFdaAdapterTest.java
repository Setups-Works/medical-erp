package com.setupsworks.marunthagam.modules.integrations.openfda;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import com.setupsworks.marunthagam.modules.integrations.api.DrugLabelReference.Failure;
import com.setupsworks.marunthagam.modules.integrations.api.DrugLabelReference.LabelLookupException;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

/** Recorded-shape openFDA answers from a local stub server; no live provider calls in CI. */
class OpenFdaAdapterTest {

    private static final String LABELS = """
            {"meta":{"results":{"skip":0,"limit":10,"total":2}},
             "results":[{"set_id":"11111111-2222-3333-4444-555555555555","effective_time":"20240102",
               "purpose":["Pain reliever"],"indications_and_usage":["temporarily relieves minor aches"],
               "warnings":["Liver warning"],
               "openfda":{"brand_name":["TYLENOL"],"generic_name":["ACETAMINOPHEN"],"manufacturer_name":["Kenvue"],
                          "route":["ORAL"]}},
              {"purpose":["no set id, skipped"]}]}""";
    private static final String NO_MATCH = "{\"error\":{\"code\":\"NOT_FOUND\",\"message\":\"No matches found!\"}}";

    private HttpServer server;
    private final AtomicReference<Integer> status = new AtomicReference<>(200);
    private final AtomicReference<String> body = new AtomicReference<>(LABELS);
    private final AtomicReference<String> lastQuery = new AtomicReference<>();
    private final AtomicReference<String> retryAfter = new AtomicReference<>();
    private final AtomicReference<Long> delayMillis = new AtomicReference<>(0L);
    private final AtomicInteger calls = new AtomicInteger();
    private final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-12-06T10:00:00Z"));

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/drug/label.json", exchange -> {
            calls.incrementAndGet();
            lastQuery.set(exchange.getRequestURI().getRawQuery());
            reply(exchange);
        });
        server.start();
    }

    private void reply(HttpExchange exchange) throws IOException {
        try {
            Thread.sleep(delayMillis.get());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        byte[] bytes = body.get().getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        if (retryAfter.get() != null) {
            exchange.getResponseHeaders().add("Retry-After", retryAfter.get());
        }
        exchange.sendResponseHeaders(status.get(), bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private OpenFdaAdapter adapter(String key, Duration timeout) {
        Clock clock = new Clock() {
            @Override public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
            @Override public Clock withZone(java.time.ZoneId zone) { return this; }
            @Override public Instant instant() { return now.get(); }
        };
        return new OpenFdaAdapter(new OpenFdaProperties("openfda", "http://127.0.0.1:" + server.getAddress().getPort(),
                key, timeout, Duration.ofHours(168), 10, 10), clock, RestClient.builder());
    }

    private String decodedQuery() {
        return URLDecoder.decode(lastQuery.get(), StandardCharsets.UTF_8);
    }

    @Test
    void searchMapsLabelsAndSendsTheKeyAndTheCleanedName() {
        var labels = adapter("secret-key", Duration.ofSeconds(2)).search("Tylenol\"; drop", 5);

        assertThat(decodedQuery()).contains("api_key=secret-key").contains("limit=5");
        assertThat(decodedQuery()).contains("openfda.brand_name:\"Tylenol drop\"");
        assertThat(labels).hasSize(1); // a row without a set_id can't be fetched again
        var l = labels.get(0);
        assertThat(l.setId()).isEqualTo("11111111-2222-3333-4444-555555555555");
        assertThat(l.brandNames()).containsExactly("TYLENOL");
        assertThat(l.genericNames()).containsExactly("ACETAMINOPHEN");
        assertThat(l.manufacturer()).isEqualTo("Kenvue");
        assertThat(l.routes()).containsExactly("ORAL");
        assertThat(l.purpose()).isEqualTo("Pain reliever");
        assertThat(l.warnings()).isEqualTo("Liver warning");
        assertThat(l.source()).isEqualTo("openfda");
        assertThat(l.fetchedAt()).isEqualTo(now.get());
    }

    @Test
    void noKeyMeansNoKeyParameter() {
        adapter(null, Duration.ofSeconds(2)).search("tylenol", 5);

        assertThat(decodedQuery()).doesNotContain("api_key");
    }

    @Test
    void noMatchesIsAnEmptySearchAndNotFoundForALabel() {
        status.set(404);
        body.set(NO_MATCH);

        assertThat(adapter(null, Duration.ofSeconds(2)).search("zzzz", 5)).isEmpty();
        assertThatThrownBy(() -> adapter(null, Duration.ofSeconds(2)).label("missing"))
                .isInstanceOfSatisfying(LabelLookupException.class, e -> assertThat(e.failure()).isEqualTo(Failure.NOT_FOUND));
    }

    @Test
    void aLabelIsCachedBySetIdForAWeekThenFetchedAgain() {
        var adapter = adapter(null, Duration.ofSeconds(2));
        String id = "11111111-2222-3333-4444-555555555555";

        adapter.label(id);
        adapter.label(id);
        assertThat(calls.get()).isEqualTo(1);

        now.set(now.get().plus(Duration.ofHours(169)));
        adapter.label(id);
        assertThat(calls.get()).isEqualTo(2);
    }

    @Test
    void searchFillsTheLabelCacheButIsNeverItselfCached() {
        var adapter = adapter(null, Duration.ofSeconds(2));

        adapter.search("tylenol", 5);
        adapter.search("tylenol", 5);
        assertThat(calls.get()).isEqualTo(2);

        adapter.label("11111111-2222-3333-4444-555555555555");
        assertThat(calls.get()).isEqualTo(2);
    }

    @Test
    void rateLimitCarriesRetryAfter() {
        status.set(429);
        retryAfter.set("30");

        assertThatThrownBy(() -> adapter(null, Duration.ofSeconds(2)).search("tylenol", 5))
                .isInstanceOfSatisfying(LabelLookupException.class, e -> {
                    assertThat(e.failure()).isEqualTo(Failure.RATE_LIMITED);
                    assertThat(e.retryAfterSeconds()).isEqualTo(30);
                });
    }

    @Test
    void serverErrorUnreadableAnswerAndTimeoutAreUnavailable() {
        status.set(503);
        assertUnavailable(() -> adapter(null, Duration.ofSeconds(2)).search("tylenol", 5));

        status.set(200);
        body.set("{\"nothing\":true}");
        assertUnavailable(() -> adapter(null, Duration.ofSeconds(2)).search("tylenol", 5));

        body.set(LABELS);
        delayMillis.set(1500L);
        assertUnavailable(() -> adapter(null, Duration.ofMillis(200)).search("tylenol", 5));
    }

    @Test
    void aBlankNameNeverCallsTheProvider() {
        assertThat(adapter(null, Duration.ofSeconds(2)).search("  \"\" ", 5)).isEmpty();
        assertThat(calls.get()).isZero();
    }

    private static void assertUnavailable(Runnable call) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(LabelLookupException.class,
                e -> assertThat(e.failure()).isEqualTo(Failure.UNAVAILABLE));
    }
}
