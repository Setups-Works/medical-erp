package com.setupsworks.marunthagam.modules.integrations.drugdb;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import com.setupsworks.marunthagam.modules.integrations.api.MedicineReference.Failure;
import com.setupsworks.marunthagam.modules.integrations.api.MedicineReference.MedicineLookupException;
import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

/** Recorded-shape DrugDB answers from a local stub server; no live provider calls in CI. */
class DrugDbAdapterTest {

    private static final String SEARCH = """
            {"fuzzy":true,"limit":2,"max_results":120,"offset":0,"products":2,"query":"Dolx 650 mg",
             "results":[{"composition":"Paracetamol (650mg)","dosage_form":"Tablet","kind":"drug",
               "manufacturer":"Micro Labs Ltd","mrp":32.28,"name":"Dolo 650 Tablet","packaging":"strip of 15 tablets",
               "product_id":"DDID9KTH4EA3","source":"vendor"},
              {"name":"No id, skipped"}],
             "searched_as":"dolo 650","total":2,"unit_ignored":true,"ignored":["mg"]}""";
    private static final String PRODUCT = """
            {"composition":"Paracetamol (650mg)","dosage_form":"Tablet","manufacturer":"Micro Labs Ltd","mrp":32.28,
             "name":"Dolo 650 Tablet","pack_type":"Strip","packaging":"strip of 15 tablets","product_id":"DDID9KTH4EA3",
             "quantity":"15","status":"active","primary_use":["Pain relief","Treatment of Fever"],
             "details":{"benefits":"long leaflet text is not kept","fact_box":{"Therapeutic Class":"PAIN ANALGESICS"}}}""";

    private HttpServer server;
    private final AtomicReference<Integer> status = new AtomicReference<>(200);
    private final AtomicReference<String> body = new AtomicReference<>(SEARCH);
    private final AtomicReference<String> lastQuery = new AtomicReference<>();
    private final AtomicReference<String> lastKey = new AtomicReference<>();
    private final AtomicReference<String> lastIfNoneMatch = new AtomicReference<>();
    private final AtomicReference<String> retryAfter = new AtomicReference<>();
    private final AtomicReference<Long> delayMillis = new AtomicReference<>(0L);
    private final AtomicInteger productCalls = new AtomicInteger();

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/v1/search", exchange -> {
            lastQuery.set(exchange.getRequestURI().getRawQuery());
            lastKey.set(exchange.getRequestHeaders().getFirst("X-Api-Key"));
            reply(exchange, status.get(), body.get(), null);
        });
        server.createContext("/v1/products/", exchange -> {
            productCalls.incrementAndGet();
            lastIfNoneMatch.set(exchange.getRequestHeaders().getFirst("If-None-Match"));
            if ("\"v1\"".equals(lastIfNoneMatch.get())) {
                reply(exchange, 304, "", "\"v1\"");
            } else {
                reply(exchange, status.get(), PRODUCT, "\"v1\"");
            }
        });
        server.start();
    }

    private void reply(com.sun.net.httpserver.HttpExchange exchange, int code, String text, String etag) throws IOException {
        try {
            Thread.sleep(delayMillis.get());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        if (etag != null) {
            exchange.getResponseHeaders().add("ETag", etag);
        }
        if (retryAfter.get() != null) {
            exchange.getResponseHeaders().add("Retry-After", retryAfter.get());
        }
        exchange.sendResponseHeaders(code, code == 304 ? -1 : bytes.length);
        if (code != 304) {
            exchange.getResponseBody().write(bytes);
        }
        exchange.close();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private final AtomicReference<Instant> now = new AtomicReference<>(Instant.parse("2026-12-06T10:00:00Z"));

    private DrugDbAdapter adapter(String key, Duration timeout) {
        Clock clock = new Clock() {
            @Override public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
            @Override public Clock withZone(java.time.ZoneId zone) { return this; }
            @Override public Instant instant() { return now.get(); }
        };
        return new DrugDbAdapter(new MedicineProviderProperties("drugdb", "http://127.0.0.1:" + server.getAddress().getPort(),
                key, timeout, Duration.ofHours(1), 10), clock, RestClient.builder());
    }

    @Test
    void searchMapsHitsAndNotesAndSendsTheKey() {
        var r = adapter("secret-key", Duration.ofSeconds(2)).search("Dolx 650 mg", 20);

        assertThat(lastQuery.get()).isEqualTo("q=Dolx%20650%20mg&limit=20");
        assertThat(lastKey.get()).isEqualTo("secret-key");
        assertThat(r.total()).isEqualTo(2);
        assertThat(r.hits()).hasSize(1); // a row without a product id can't be picked
        var h = r.hits().get(0);
        assertThat(h.productId()).isEqualTo("DDID9KTH4EA3");
        assertThat(h.name()).isEqualTo("Dolo 650 Tablet");
        assertThat(h.composition()).isEqualTo("Paracetamol (650mg)");
        assertThat(h.manufacturer()).isEqualTo("Micro Labs Ltd");
        assertThat(h.packaging()).isEqualTo("strip of 15 tablets");
        assertThat(h.mrp()).isEqualByComparingTo(new BigDecimal("32.28"));
        assertThat(r.notes().fuzzy()).isTrue();
        assertThat(r.notes().searchedAs()).isEqualTo("dolo 650");
        assertThat(r.notes().unitIgnored()).isTrue();
        assertThat(r.notes().ignored()).containsExactly("mg");
    }

    @Test
    void noKeyMeansNoKeyHeader() {
        adapter(null, Duration.ofSeconds(2)).search("dolo", 5);
        assertThat(lastKey.get()).isNull();
    }

    @Test
    void productKeepsOnlyTheFormFieldsAndIsCachedForAnHour() {
        var a = adapter(null, Duration.ofSeconds(2));
        var p = a.product("DDID9KTH4EA3");
        assertThat(p.packType()).isEqualTo("Strip");
        assertThat(p.packQuantity()).isEqualByComparingTo("15");
        assertThat(p.primaryUse()).containsExactly("Pain relief", "Treatment of Fever");
        assertThat(p.therapeuticClass()).isEqualTo("PAIN ANALGESICS");
        assertThat(p.source()).isEqualTo("drugdb");
        assertThat(p.fetchedAt()).isEqualTo(now.get());

        a.product("DDID9KTH4EA3");
        assertThat(productCalls.get()).as("second call is served from the cache").isEqualTo(1);

        // After the hour it asks again with the ETag; 304 keeps the copy.
        now.set(now.get().plus(Duration.ofMinutes(61)));
        assertThat(a.product("DDID9KTH4EA3").name()).isEqualTo("Dolo 650 Tablet");
        assertThat(productCalls.get()).isEqualTo(2);
        assertThat(lastIfNoneMatch.get()).isEqualTo("\"v1\"");
    }

    @Test
    void providerErrorsBecomeOurFailures() {
        var a = adapter(null, Duration.ofSeconds(2));
        status.set(404);
        assertFailure(() -> a.product("DDIDNOPE0000"), Failure.NOT_FOUND);
        status.set(429);
        retryAfter.set("30");
        assertThatThrownBy(() -> a.search("dolo", 5)).isInstanceOfSatisfying(MedicineLookupException.class, e -> {
            assertThat(e.failure()).isEqualTo(Failure.RATE_LIMITED);
            assertThat(e.retryAfterSeconds()).isEqualTo(30);
        });
        retryAfter.set(null);
        status.set(403); // plan ended
        assertFailure(() -> a.search("dolo", 5), Failure.UNAVAILABLE);
        status.set(502);
        assertFailure(() -> a.search("dolo", 5), Failure.UNAVAILABLE);
    }

    @Test
    void unreadableAnswerIsUnavailable() {
        body.set("{\"nothing\":true}");
        assertFailure(() -> adapter(null, Duration.ofSeconds(2)).search("dolo", 5), Failure.UNAVAILABLE);
    }

    @Test
    void slowProviderTimesOutAsUnavailable() {
        delayMillis.set(1500L);
        assertFailure(() -> adapter(null, Duration.ofMillis(300)).search("dolo", 5), Failure.UNAVAILABLE);
    }

    private static void assertFailure(Runnable call, Failure expected) {
        assertThatThrownBy(call::run).isInstanceOfSatisfying(MedicineLookupException.class,
                e -> assertThat(e.failure()).isEqualTo(expected));
    }
}
