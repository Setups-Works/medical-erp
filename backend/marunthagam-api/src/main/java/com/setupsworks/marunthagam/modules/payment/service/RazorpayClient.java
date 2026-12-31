package com.setupsworks.marunthagam.modules.payment.service;

import java.math.BigDecimal;
import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.payment.domain.OnlinePaymentRefund;
import com.setupsworks.marunthagam.modules.payment.domain.OnlinePaymentRequest;
import com.setupsworks.marunthagam.modules.payment.domain.OnlinePaymentRequest.Kind;
import com.setupsworks.marunthagam.modules.payment.domain.OnlinePaymentRequest.Link;
import com.setupsworks.marunthagam.modules.payment.domain.OnlinePaymentRequest.Status;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import tools.jackson.databind.JsonNode;

/** Every call to Razorpay, and the reading of its answers. Call it with no database transaction open. */
@Component
class RazorpayClient {

    /** Razorpay refused the call, could not be reached or said something we can't use. */
    static final class NoAnswerException extends RuntimeException {

        NoAnswerException(Throwable cause) {
            super("No usable answer from Razorpay", cause);
        }
    }

    /** One business's keys, opened. Never returned, logged or audited. */
    record Keys(String keyId, String secret) {

        static boolean test(String keyId) {
            return keyId.startsWith("rzp_test_");
        }

        private boolean live() {
            return keyId.startsWith("rzp_live_");
        }

        /** Never the secret. */
        @Override
        public String toString() {
            return "Keys[" + keyId + "]";
        }
    }

    /** A request as Razorpay has it now. */
    record Seen(Link link, Status status, String paymentId, Instant paidAt) {

        private static Seen of(Link link, Status status) {
            return new Seen(link, status, null, null);
        }
    }

    /** A refund as Razorpay has it now; {@code failure} says why when it failed. */
    record SeenRefund(OnlinePaymentRefund.Status status, String providerId, String failure) {
    }

    private static final String QR = "/payments/qr_codes";
    private static final int MAX_PICTURE = 1_000_000;
    private static final int MAX_FAILURE = 200;
    private static final Logger log = LoggerFactory.getLogger(RazorpayClient.class);

    private final RestClient http;
    private final RestClient pictures;
    private final List<String> imageHosts;

    RazorpayClient(@Value("${meno.payment.gateway.api-url:https://api.razorpay.com/v1}") String apiUrl,
            @Value("${meno.payment.gateway.image-hosts:rzp.io}") List<String> imageHosts) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(10));
        this.http = RestClient.builder().baseUrl(apiUrl).requestFactory(factory).build();
        this.pictures = RestClient.builder().requestFactory(factory).build();
        this.imageHosts = imageHosts;
    }

    /** Lists one payment link with the keys. Nothing is created. */
    boolean accepts(Keys keys) {
        try {
            get(keys, "/payment_links?count=1");
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    // ------------------------------------------------------------------ asking for money

    /** UPI apps can't scan a QR made with test keys, so those get the link, which can be paid in test mode. */
    Seen ask(Keys keys, UUID id, BigDecimal amount, Instant until) {
        try {
            Seen qr = keys.live() ? upiQr(keys, id, amount, until) : null;
            return usable(qr != null ? qr : link(keys, id, amount, until));
        } catch (RestClientException e) {
            throw new NoAnswerException(e);
        }
    }

    Seen read(Keys keys, OnlinePaymentRequest r) {
        try {
            return usable(r.getKind() == Kind.UPI_QR ? qr(keys, r, get(keys, QR + "/{id}", r.getLinkId()))
                    : link(get(keys, "/payment_links/{id}", r.getLinkId())));
        } catch (RestClientException e) {
            throw new NoAnswerException(e);
        }
    }

    /** Stops it being paid. When Razorpay refuses, it was paid or ended a moment ago: the answer says which. */
    Seen cancel(Keys keys, OnlinePaymentRequest r) {
        try {
            return usable(r.getKind() == Kind.UPI_QR ? qr(keys, r, closeQr(keys, r.getLinkId()))
                    : link(post(keys, "/payment_links/{id}/cancel", r.getLinkId()).retrieve().body(JsonNode.class)));
        } catch (RestClientException refused) {
            return read(keys, r);
        }
    }

    /** Razorpay's picture of the QR as a data URI, so the browser loads nothing from outside. Null when it can't be used. */
    String picture(String url) {
        try {
            URI uri = URI.create(url);
            if (uri.getHost() == null || imageHosts.stream().noneMatch(uri.getHost()::equals)) {
                return null;
            }
            var res = pictures.get().uri(uri).retrieve().toEntity(byte[].class);
            MediaType type = res.getHeaders().getContentType();
            byte[] body = res.getBody();
            if (type == null
                    || !(MediaType.IMAGE_PNG.isCompatibleWith(type) || MediaType.IMAGE_JPEG.isCompatibleWith(type))
                    || body == null || body.length == 0 || body.length > MAX_PICTURE) {
                return null;
            }
            return "data:" + type.getType() + "/" + type.getSubtype() + ";base64,"
                    + Base64.getEncoder().encodeToString(body);
        } catch (IllegalArgumentException | RestClientException e) {
            return null;
        }
    }

    private Seen link(Keys keys, UUID id, BigDecimal amount, Instant until) {
        return link(post(keys, "/payment_links").contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("amount", paise(amount), "currency", "INR", "accept_partial", false,
                        "description", "Pharmacy bill", "reference_id", id.toString().replace("-", ""),
                        "expire_by", until.getEpochSecond(),
                        "options", Map.of("checkout", Map.of("method",
                                Map.of("upi", true, "card", false, "netbanking", false, "wallet", false)))))
                .retrieve().body(JsonNode.class));
    }

    /** Null when Razorpay refuses it (QR Codes are switched on per account, on request) or its picture can't be shown. */
    private Seen upiQr(Keys keys, UUID id, BigDecimal amount, Instant until) {
        JsonNode qr;
        try {
            qr = post(keys, QR).contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("type", "upi_qr", "usage", "single_use", "fixed_amount", true, "name", "Pharmacy bill",
                            "payment_amount", paise(amount), "close_by", until.getEpochSecond(),
                            "notes", Map.of("request", id.toString())))
                    .retrieve().body(JsonNode.class);
        } catch (HttpClientErrorException refused) {
            log.info("Razorpay refused a UPI QR ({}); using a payment link", refused.getStatusCode());
            return null;
        }
        if (qr == null || text(qr, "id").isEmpty()) {
            return null;
        }
        String qrId = text(qr, "id");
        String content = text(qr, "image_content");
        String shown = content.startsWith("upi://") && content.length() <= 500 ? content : text(qr, "image_url");
        if (!shown.startsWith("upi://") && picture(shown) == null) {
            closeQr(keys, qrId);
            return null;
        }
        return Seen.of(new Link(Kind.UPI_QR, qrId, shown), Status.WAITING);
    }

    private JsonNode closeQr(Keys keys, String qrId) {
        return post(keys, QR + "/{id}/close", qrId).retrieve().body(JsonNode.class);
    }

    /** Paid only with a captured payment of the whole amount; money seen but not captured yet keeps waiting. */
    private Seen qr(Keys keys, OnlinePaymentRequest r, JsonNode qr) {
        if (qr == null || text(qr, "id").isEmpty()) {
            return null;
        }
        Link link = new Link(Kind.UPI_QR, text(qr, "id"), r.getUrl());
        String reason = text(qr, "close_reason");
        if (qr.path("payments_amount_received").asLong(0) > 0 || "paid".equals(reason)) {
            JsonNode paid = get(keys, QR + "/{id}/payments", link.id());
            for (JsonNode p : paid == null ? List.<JsonNode>of() : paid.path("items")) {
                if ("captured".equals(text(p, "status")) && p.path("amount").asLong() == paise(r.getAmount())) {
                    return new Seen(link, Status.PAID, p.path("id").asString(), at(p));
                }
            }
            return Seen.of(link, Status.WAITING);
        }
        if (!"closed".equals(text(qr, "status"))) {
            return Seen.of(link, Status.WAITING);
        }
        return Seen.of(link, "on_demand".equals(reason) ? Status.CANCELLED : Status.EXPIRED);
    }

    /** Null when the answer is not a payment link. A link counts as paid only with its captured payment. */
    private static Seen link(JsonNode answer) {
        if (answer == null || text(answer, "id").isEmpty() || text(answer, "short_url").isEmpty()) {
            return null;
        }
        Link link = new Link(Kind.LINK, text(answer, "id"), text(answer, "short_url"));
        String status = text(answer, "status");
        for (JsonNode p : answer.path("payments")) {
            if ("paid".equals(status) && "captured".equals(text(p, "status"))) {
                return new Seen(link, Status.PAID, p.path("payment_id").asString(), at(p));
            }
        }
        return Seen.of(link, switch (status) {
            case "cancelled" -> Status.CANCELLED;
            case "expired" -> Status.EXPIRED;
            default -> Status.WAITING;
        });
    }

    // ------------------------------------------------------------------ sending money back

    /**
     * Sends a refund, or reads one back; empty when no answer was seen, so it stays as it is. The refund's own id is both
     * Razorpay's idempotency key and its receipt, so sending an unanswered one {@code again} never pays the customer twice.
     */
    Optional<SeenRefund> refund(Keys keys, String paymentId, OnlinePaymentRefund refund, boolean again) {
        try {
            if (refund.getProviderRefundId() != null) {
                return seen(get(keys, "/refunds/{id}", refund.getProviderRefundId()));
            }
            JsonNode before = again ? sentBefore(keys, paymentId, refund) : null;
            if (before != null) {
                return seen(before);
            }
        } catch (RestClientException e) {
            // A failed read never fails a refund: it may have been paid, and one marked failed could be sent again.
            return Optional.empty();
        }
        try {
            return seen(post(keys, "/payments/{id}/refund", paymentId)
                    .header("X-Refund-Idempotency", refund.getId().toString()).contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("amount", paise(refund.getAmount()), "speed", "normal", "receipt",
                            refund.getId().toString()))
                    .retrieve().body(JsonNode.class));
        } catch (HttpClientErrorException e) {
            // Busy, or still working on the same request: not a refusal.
            return List.of(408, 409, 429).contains(e.getStatusCode().value()) ? Optional.empty()
                    : Optional.of(new SeenRefund(OnlinePaymentRefund.Status.FAILED, null, said(e)));
        } catch (RestClientException e) {
            return Optional.empty();
        }
    }

    /** The refund as Razorpay holds it, when an earlier try did arrive; null when it never did. */
    private JsonNode sentBefore(Keys keys, String paymentId, OnlinePaymentRefund refund) {
        JsonNode all = get(keys, "/payments/{id}/refunds?count=100", paymentId);
        for (JsonNode n : all == null ? List.<JsonNode>of() : all.path("items")) {
            if (refund.getId().toString().equals(text(n, "receipt"))) {
                return n;
            }
        }
        return null;
    }

    private static Optional<SeenRefund> seen(JsonNode refund) {
        if (refund == null || text(refund, "id").isEmpty()) {
            return Optional.empty();
        }
        String id = text(refund, "id");
        return Optional.of(switch (text(refund, "status")) {
            case "processed" -> new SeenRefund(OnlinePaymentRefund.Status.PROCESSED, id, null);
            case "failed" -> new SeenRefund(OnlinePaymentRefund.Status.FAILED, id,
                    "Razorpay could not send this refund.");
            default -> new SeenRefund(OnlinePaymentRefund.Status.PENDING, id, null);
        });
    }

    /** Razorpay's own words ("Your account does not have enough balance…"), which say what to do. */
    private static String said(HttpClientErrorException e) {
        String said = "";
        try {
            JsonNode body = e.getResponseBodyAs(JsonNode.class);
            said = body == null ? "" : text(body.path("error"), "description").replaceAll("\\p{Cntrl}", " ").strip();
        } catch (RuntimeException unreadable) {
            // the general sentence below
        }
        if (said.isEmpty()) {
            return "Razorpay refused this refund.";
        }
        return said.length() > MAX_FAILURE ? said.substring(0, MAX_FAILURE) : said;
    }

    // ------------------------------------------------------------------ helpers

    private JsonNode get(Keys keys, String path, Object... values) {
        return http.get().uri(path, values).headers(h -> h.setBasicAuth(keys.keyId(), keys.secret())).retrieve()
                .body(JsonNode.class);
    }

    private RestClient.RequestBodySpec post(Keys keys, String path, Object... values) {
        return http.post().uri(path, values).headers(h -> h.setBasicAuth(keys.keyId(), keys.secret()));
    }

    private static Seen usable(Seen seen) {
        if (seen == null) {
            throw new NoAnswerException(null);
        }
        return seen;
    }

    private static long paise(BigDecimal amount) {
        return amount.movePointRight(2).longValueExact();
    }

    private static Instant at(JsonNode payment) {
        return Instant.ofEpochSecond(payment.path("created_at").asLong());
    }

    private static String text(JsonNode node, String field) {
        return node.path(field).asString("");
    }
}
