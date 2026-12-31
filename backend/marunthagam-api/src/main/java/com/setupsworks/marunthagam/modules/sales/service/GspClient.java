package com.setupsworks.marunthagam.modules.sales.service;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.UUID;

import com.setupsworks.marunthagam.common.crypto.SensitiveFieldCipher;
import com.setupsworks.marunthagam.common.error.ErrorKind;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.web.PublicUrlGuard;
import com.setupsworks.marunthagam.modules.sales.domain.GspConnection;
import com.setupsworks.marunthagam.modules.sales.domain.GspSecret;
import com.setupsworks.marunthagam.modules.sales.repository.GspConnectionRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Talks to the business's GST provider: posts the portal's JSON with the business's key and hands back the answer. The
 * outcome is kept on the connection in its own transaction, so a refused invoice still shows why.
 */
@Component
class GspClient {

    private final GspConnectionRepository connections;
    private final GspProperties properties;
    private final SensitiveFieldCipher cipher;
    private final JsonMapper json;
    private final Clock clock;
    private final TransactionTemplate own;
    private final HttpClient http;

    GspClient(GspConnectionRepository connections, GspProperties properties, SensitiveFieldCipher cipher, JsonMapper json, Clock clock, PlatformTransactionManager transactions) {
        this.connections = connections;
        this.properties = properties;
        this.cipher = cipher;
        this.json = json;
        this.clock = clock;
        this.own = new TransactionTemplate(transactions);
        this.own.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.http = HttpClient.newBuilder().connectTimeout(properties.timeout()).followRedirects(HttpClient.Redirect.NEVER).build();
    }

    GspConnection connection() {
        return connections.findByTenantId(TenantContext.requireTenantId())
                .orElseThrow(() -> new MarunthagamException(ErrorKind.RULE_VIOLATION, "GSP_NOT_CONNECTED", "Connect your GST provider on the Integrations page first."));
    }

    /** The answer's fields, unwrapped from {@code data} / {@code result} when the provider wraps them. */
    JsonNode post(GspConnection c, String url, String body) {
        HttpResponse<String> response = call(c, HttpRequest.newBuilder().header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8)), url);
        if (response.statusCode() / 100 != 2) {
            throw failed("The provider answered " + response.statusCode() + ": " + message(response.body()));
        }
        JsonNode root = tree(response.body());
        // A refusal can come back as 200: Success "N" (ClearTax), Status 0 (the portal's own shape).
        if ("N".equals(root.path("Success").asString("")) || "0".equals(root.path("Status").asString("")) || "0".equals(root.path("status").asString(""))) {
            throw failed("The provider refused it: " + message(response.body()));
        }
        for (String wrapper : new String[] { "data", "Data", "result", "Result" }) {
            JsonNode inner = root.path(wrapper);
            if (inner.isString() && inner.asString().startsWith("{")) {
                inner = tree(inner.asString());
            }
            if (inner.isObject()) {
                return inner;
            }
        }
        return root;
    }

    GspSecret secret(GspConnection c) {
        UUID tenant = TenantContext.requireTenantId();
        return GspSecret.parse(cipher.open(tenant, tenant, c.getSecretCipher(), c.getSecretNonce(), c.getWrappedKey(), c.getKeyId()));
    }

    /** Reaches the address with the key without creating anything; only a refused key or no answer is a failure. */
    void test() {
        GspConnection c = connection();
        int status = call(c, HttpRequest.newBuilder().GET(), c.getEinvoiceUrl()).statusCode();
        if (status == 401 || status == 403) {
            throw failed("The provider refused the key (" + status + ").");
        }
        if (status >= 500) {
            throw failed("The provider answered " + status + ".");
        }
        ok();
    }

    void ok() {
        record(null);
    }

    MarunthagamException failed(String why) {
        String short_ = why.length() > 300 ? why.substring(0, 300) : why;
        record(short_);
        return new MarunthagamException(ErrorKind.PROVIDER_FAILED, "GSP_PROVIDER_ERROR", short_);
    }

    private void record(String error) {
        UUID tenant = TenantContext.requireTenantId();
        own.executeWithoutResult(s -> {
            if (error == null) {
                connections.answered(tenant, clock.instant());
            } else {
                connections.failed(tenant, error, clock.instant());
            }
        });
    }

    private HttpResponse<String> call(GspConnection c, HttpRequest.Builder request, String url) {
        String problem = PublicUrlGuard.problem(url, properties.allowInsecure());
        if (problem != null) {
            throw failed(problem);
        }
        GspSecret secret = secret(c);
        request.header(c.getAuthHeader(), secret.key());
        secret.headers().forEach(request::header);
        try {
            return http.send(request.uri(URI.create(url)).timeout(properties.timeout()).build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw failed("The provider could not be reached.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw failed("The call to the provider was interrupted.");
        }
    }

    private JsonNode tree(String body) {
        try {
            return json.readTree(body);
        } catch (RuntimeException e) {
            throw failed("The provider's answer was not JSON.");
        }
    }

    private String message(String body) {
        try {
            JsonNode root = json.readTree(body);
            JsonNode first = root.path("ErrorDetails").path(0);
            for (JsonNode at : new JsonNode[] { first, root, root.path("error") }) {
                for (String field : new String[] { "error_message", "ErrorMessage", "message", "error" }) {
                    if (at.path(field).isString() && !at.path(field).asString().isBlank()) {
                        return at.path(field).asString();
                    }
                }
            }
        } catch (RuntimeException ignored) {
            // not JSON: the status alone is the message
        }
        return "no reason given";
    }
}
