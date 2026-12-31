package com.setupsworks.marunthagam.modules.integrations.ifsc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;

import com.setupsworks.marunthagam.modules.integrations.api.IfscDirectory.BankBranch;
import com.setupsworks.marunthagam.modules.integrations.api.IfscDirectory.IfscLookupException;
import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Recorded-shape answers of ifsc.razorpay.com from a local stub server; no live calls in CI. */
class RazorpayIfscAdapterTest {

    private static final String FOUND = """
            {"DISTRICT":"CHENNAI","IMPS":true,"CENTRE":"CHENNAI","NEFT":true,"MICR":"600485011","RTGS":true,
             "CONTACT":"","BRANCH":"ANNA NAGAR","ADDRESS":"3RD AVENUE, ANNA NAGAR","STATE":"TAMIL NADU",
             "CITY":"CHENNAI","ISO3166":"IN-TN","UPI":true,"SWIFT":null,"BANK":"Kotak Mahindra Bank",
             "BANKCODE":"KKBK","IFSC":"KKBK0000469"}""";

    private HttpServer server;
    private final AtomicReference<Integer> status = new AtomicReference<>(200);
    private final AtomicReference<String> body = new AtomicReference<>(FOUND);
    private final AtomicReference<Long> delayMillis = new AtomicReference<>(0L);
    private final AtomicReference<String> lastPath = new AtomicReference<>();

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            lastPath.set(exchange.getRequestURI().toString());
            try {
                Thread.sleep(delayMillis.get());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            byte[] bytes = body.get().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status.get(), bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private RazorpayIfscAdapter adapter(Duration timeout) {
        return new RazorpayIfscAdapter(new IfscProviderProperties("razorpay",
                "http://127.0.0.1:" + server.getAddress().getPort(), timeout));
    }

    @Test
    void mapsTheBranchAndSendsOnlyTheIfsc() {
        assertThat(adapter(Duration.ofSeconds(2)).branch("KKBK0000469")).contains(new BankBranch("Kotak Mahindra Bank",
                "ANNA NAGAR", "3RD AVENUE, ANNA NAGAR", "CHENNAI", "CHENNAI", "TAMIL NADU"));
        assertThat(lastPath.get()).isEqualTo("/KKBK0000469");
    }

    @Test
    void anUnknownIfscIsEmptyNotAnError() {
        status.set(404);
        body.set("\"Not Found\"");
        assertThat(adapter(Duration.ofSeconds(2)).branch("KKBK0999999")).isEmpty();
    }

    @Test
    void anAnswerAboutAnotherIfscIsRefused() {
        assertThatThrownBy(() -> adapter(Duration.ofSeconds(2)).branch("HDFC0001234"))
                .isInstanceOf(IfscLookupException.class);
    }

    @Test
    void errorsTimeoutsAndGarbageAreUnavailable() {
        for (int failure : new int[] { 429, 503 }) {
            status.set(failure);
            assertThatThrownBy(() -> adapter(Duration.ofSeconds(2)).branch("KKBK0000469"))
                    .isInstanceOf(IfscLookupException.class);
        }

        status.set(200);
        body.set("<html>oops</html>");
        assertThatThrownBy(() -> adapter(Duration.ofSeconds(2)).branch("KKBK0000469"))
                .isInstanceOf(IfscLookupException.class);

        body.set(FOUND);
        delayMillis.set(1_500L);
        assertThatThrownBy(() -> adapter(Duration.ofMillis(300)).branch("KKBK0000469"))
                .isInstanceOf(IfscLookupException.class);
    }
}
