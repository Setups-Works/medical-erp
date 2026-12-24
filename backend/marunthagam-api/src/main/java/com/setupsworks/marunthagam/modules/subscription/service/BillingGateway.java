package com.setupsworks.marunthagam.modules.subscription.service;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.setupsworks.marunthagam.common.error.MarunthagamException;

import tools.jackson.databind.JsonNode;

/** Razorpay Payment Links: the only class that speaks the provider's format. Amounts travel in paise. */
@Component
class BillingGateway {

    record Paid(String paymentId, BigDecimal amount, Instant at) {
    }

    /** {@code status} is Marunthagam's own: CREATED (still open), PAID, CANCELLED or EXPIRED. */
    record Snapshot(String linkId, String url, String status, List<Paid> payments) {
    }

    private final BillingGatewayProperties properties;
    private final RestClient http;

    BillingGateway(BillingGatewayProperties properties) {
        this.properties = properties;
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(10));
        this.http = RestClient.builder().baseUrl(properties.apiUrl()).requestFactory(factory)
                .defaultHeaders(h -> h.setBasicAuth(properties.keyId(), properties.keySecret())).build();
    }

    Snapshot create(UUID reference, BigDecimal amount, String description) {
        Map<String, Object> body = Map.of("amount", amount.movePointRight(2).longValueExact(), "currency", "INR",
                "accept_partial", false, "description", description,
                "reference_id", reference.toString().replace("-", ""));
        return call(() -> http.post().uri("/payment_links").contentType(MediaType.APPLICATION_JSON).body(body)
                .retrieve().body(JsonNode.class));
    }

    Snapshot fetch(String linkId) {
        return call(() -> http.get().uri("/payment_links/{id}", linkId).retrieve().body(JsonNode.class));
    }

    Snapshot cancel(String linkId) {
        return call(() -> http.post().uri("/payment_links/{id}/cancel", linkId).retrieve().body(JsonNode.class));
    }

    /** HMAC-SHA256 of the body exactly as received, in hex, compared in constant time. */
    boolean signed(byte[] body, String signature) {
        if (properties.webhookSecret().isBlank() || signature == null) {
            return false;
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(properties.webhookSecret().getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return MessageDigest.isEqual(HexFormat.of().formatHex(mac.doFinal(body)).getBytes(StandardCharsets.UTF_8),
                    signature.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private interface Request {
        JsonNode send();
    }

    private Snapshot call(Request request) {
        JsonNode link;
        try {
            link = request.send();
        } catch (RestClientException e) {
            throw unavailable();
        }
        if (link == null || link.path("id").asString("").isEmpty()) {
            throw unavailable();
        }
        var payments = new ArrayList<Paid>();
        for (JsonNode p : link.path("payments")) {
            if ("captured".equals(p.path("status").asString(""))) {
                payments.add(new Paid(p.path("payment_id").asString(), BigDecimal.valueOf(p.path("amount").asLong(), 2),
                        Instant.ofEpochSecond(p.path("created_at").asLong())));
            }
        }
        String status = switch (link.path("status").asString("")) {
            case "paid" -> "PAID";
            case "cancelled" -> "CANCELLED";
            case "expired" -> "EXPIRED";
            default -> "CREATED";
        };
        return new Snapshot(link.path("id").asString(), link.path("short_url").asString(""), status, payments);
    }

    private static MarunthagamException unavailable() {
        return new MarunthagamException(HttpStatus.BAD_GATEWAY, "SUBSCRIPTION_GATEWAY_UNAVAILABLE",
                "The payment provider could not be reached. Try again in a little while.");
    }
}
