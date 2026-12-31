package com.setupsworks.marunthagam;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import com.setupsworks.marunthagam.support.TestcontainersConfiguration;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Observability (Hub #137): with the overlay settings the Prometheus scrape endpoint is served on a separate management
 * port and carries JVM, HTTP and connection-pool metrics, while the public port never serves it. Without the overlay
 * (production default) the endpoint is not exposed at all.
 */
@Testcontainers(disabledWithoutDocker = true)
@Import(TestcontainersConfiguration.class)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "meno.security.jwt.allow-ephemeral-key=true",
        "management.server.port=${test.management.port}",
        "management.endpoints.web.exposure.include=health,info,prometheus",
        // Spring Boot tests switch metric exporters off unless asked.
        "management.defaults.metrics.export.enabled=true",
        "management.prometheus.metrics.export.enabled=true"
})
class PrometheusMetricsIntegrationTest {

    static {
        try (ServerSocket s = new ServerSocket(0)) {
            System.setProperty("test.management.port", String.valueOf(s.getLocalPort()));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @LocalServerPort
    int port;

    private static HttpResponse<String> get(String url) throws Exception {
        return HttpClient.newHttpClient().send(HttpRequest.newBuilder(URI.create(url)).GET().build(),
                HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void metricsAreServedOnTheManagementPortOnly() throws Exception {
        String management = System.getProperty("test.management.port");
        get("http://localhost:" + port + "/actuator/health"); // records one http_server_requests sample
        HttpResponse<String> scrape = get("http://localhost:" + management + "/actuator/prometheus");
        assertThat(scrape.statusCode()).isEqualTo(200);
        assertThat(scrape.body()).contains("jvm_memory_used_bytes").contains("hikaricp_connections_active")
                .contains("http_server_requests_seconds");

        // The public port must not serve metrics (it answers 401/403/404, never 200).
        assertThat(get("http://localhost:" + port + "/actuator/prometheus").statusCode()).isNotEqualTo(200);
        // With a separate management port every actuator endpoint, health included, moves there; production keeps the
        // default (no separate port) so App Service and the deploy smoke test still use /actuator/health.
        assertThat(get("http://localhost:" + management + "/actuator/health").statusCode()).isEqualTo(200);
    }
}
