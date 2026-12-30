package com.setupsworks.marunthagam.modules.payment.service;

import java.math.BigDecimal;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.common.persistence.Uuids;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.identity.api.BranchAccess;
import com.setupsworks.marunthagam.modules.payment.repository.PaymentGatewayRequestStore;
import com.setupsworks.marunthagam.modules.payment.repository.PaymentGatewayRequestStore.Request;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory;
import com.setupsworks.marunthagam.modules.tenancy.api.BranchDirectory.BranchSummary;
import com.setupsworks.marunthagam.modules.tenancy.api.PracticeCompanies;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import tools.jackson.databind.JsonNode;

/**
 * POS-08: asks for a bill's amount through the business's own Razorpay account. With live keys it
 * is a UPI QR any UPI app scans; with test keys, or until Razorpay switches QR Codes on, a UPI-only payment link as a QR; "paid" comes only from what Razorpay answers when it is read back. Nothing is
 * posted here: the bill carries the payment id as its reference. No database transaction is open while Razorpay is called.
 */
@Service
public class CounterPaymentService {

    private static final String BILL = "sales.bill.create";
    /** Razorpay refuses a link that ends in less than 15 minutes. */
    private static final int SHORTEST_MINUTES = 16;
    /** Razorpay ends a UPI QR after two hours at the latest. */
    private static final int LONGEST_MINUTES = 115;
    private static final String QR = "/payments/qr_codes";
    private static final int MAX_PICTURE = 1_000_000;
    private static final Logger log = LoggerFactory.getLogger(CounterPaymentService.class);

    @Schema(name = "CounterGateway")
    public record Ready(boolean ready, boolean testMode) {
    }

    @Schema(name = "CounterPaymentRequest")
    public record Ask(@NotNull UUID branchId,
            @NotNull @Pattern(regexp = "\\d{1,9}(\\.\\d{1,2})?", message = "Enter an amount with up to 2 decimals.") String amount) {
    }

    /**
     * status: WAITING, PAID, CANCELLED or EXPIRED. kind UPI_QR is scanned inside a UPI app: {@code image} is Razorpay's
     * picture of it (only when asked for), or {@code url} is the upi:// text to draw. kind LINK: {@code url} is a web page.
     */
    @Schema(name = "CounterPayment")
    public record View(UUID id, String amount, String kind, String url, String image, String status, String paymentId, Instant paidAt) {
    }

    private record Seen(String kind, String linkId, String url, String status, String paymentId, Instant paidAt) {
    }

    private final PaymentGatewayService gateway;
    private final PaymentGatewayRequestStore requests;
    private final GatewayBillLink bills;
    private final BranchDirectory branches;
    private final BranchAccess branchAccess;
    private final PracticeCompanies practice;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final Duration life;
    private final List<String> imageHosts;
    private final RestClient pictures;

    CounterPaymentService(PaymentGatewayService gateway, PaymentGatewayRequestStore requests, GatewayBillLink bills, BranchDirectory branches,
            BranchAccess branchAccess, PracticeCompanies practice, PermissionChecker permissions, AuditRecorder audit,
            PlatformTransactionManager manager, Clock clock,
            @Value("${meno.payment.gateway.request-minutes:20}") int minutes,
            @Value("${meno.payment.gateway.image-hosts:rzp.io}") List<String> imageHosts) {
        this.gateway = gateway;
        this.requests = requests;
        this.bills = bills;
        this.branches = branches;
        this.branchAccess = branchAccess;
        this.practice = practice;
        this.permissions = permissions;
        this.audit = audit;
        this.tx = new TransactionTemplate(manager);
        this.clock = clock;
        this.life = Duration.ofMinutes(Math.clamp(minutes, SHORTEST_MINUTES, LONGEST_MINUTES));
        this.imageHosts = imageHosts;
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(10));
        this.pictures = RestClient.builder().requestFactory(factory).build();
    }

    /** What the counter may know about the connection: never the key. */
    public Ready ready() {
        permissions.require(BILL);
        UUID tenantId = TenantContext.requireTenantId();
        var s = gateway.read(tenantId);
        boolean on = s.enabled() && !isPractice(tenantId);
        return new Ready(on, on && s.keyId().startsWith("rzp_test_"));
    }

    public View ask(Ask in, String key) {
        permissions.require(BILL);
        UUID tenantId = TenantContext.requireTenantId();
        UUID userId = TenantContext.userId().orElseThrow();
        BigDecimal amount = new BigDecimal(in.amount());
        if (amount.compareTo(BigDecimal.ONE) < 0) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "PAYMENT_REQUEST_AMOUNT_TOO_SMALL",
                    "Razorpay takes ₹1 or more.").setProperty("field", "amount");
        }
        requireBranch(tenantId, userId, in.branchId());
        if (!ready().ready()) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PAYMENT_GATEWAY_OFF",
                    "Razorpay is not switched on. Check it in Integrations.");
        }
        var keys = gateway.keys(tenantId);
        UUID id = Uuids.v7();
        boolean started = Boolean.TRUE.equals(tx.execute(
                s -> requests.start(tenantId, id, in.branchId(), key, amount, userId, clock.instant())));
        if (!started) {
            return replay(tenantId, key, in.branchId(), amount);
        }
        Seen made;
        try {
            // UPI apps can't scan a QR made with test keys, so those keep the link, which can be paid in test mode.
            made = keys.keyId().startsWith("rzp_live_") ? upiQr(keys, id, amount) : null;
            if (made == null) {
                made = link(keys, id, amount);
            }
        } catch (RestClientException e) {
            made = null;
        }
        if (made == null) {
            // A link Razorpay made without our seeing the answer was never shown to anyone, and ends by itself.
            tx.executeWithoutResult(s -> requests.move(tenantId, id, "FAILED", null, null, null, null, null, userId, clock.instant()));
            throw unavailable();
        }
        Seen link = made;
        tx.executeWithoutResult(s -> {
            requests.move(tenantId, id, link.status(), link.kind(), link.linkId(), link.url(), link.paymentId(), link.paidAt(), userId,
                    clock.instant());
            audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.CUSTOMER_RECEIPT, id,
                    "Asked for a counter payment of " + amount.toPlainString() + " through Razorpay"));
        });
        return shown(view(tenantId, id));
    }

    /** Reads the link back from Razorpay. */
    public View check(UUID id) {
        permissions.require(BILL);
        UUID tenantId = TenantContext.requireTenantId();
        Request r = own(tenantId, id);
        return "WAITING".equals(r.status()) ? sync(tenantId, r) : view(r);
    }

    /**
     * Reads one request back from Razorpay and keeps what it says: the one path of the counter, the webhook and "Check
     * again". No permission check: the caller has made its own.
     */
    View sync(UUID tenantId, Request r) {
        if (r.linkId() == null || "PAID".equals(r.status())) {
            return view(r);
        }
        try {
            return save(tenantId, r, fetch(tenantId, r));
        } catch (RestClientException e) {
            throw unavailable();
        }
    }

    /** Stops the link being paid. If the customer paid first, the answer is PAID and nothing is cancelled. */
    public View cancel(UUID id) {
        permissions.require(BILL);
        UUID tenantId = TenantContext.requireTenantId();
        Request r = own(tenantId, id);
        if (!"WAITING".equals(r.status())) {
            return view(r);
        }
        var keys = gateway.keys(tenantId);
        try {
            Seen seen;
            try {
                seen = "UPI_QR".equals(r.kind()) ? seenQr(keys, r, closeQr(keys, r.linkId()))
                        : seen(gateway.http().post().uri("/payment_links/{id}/cancel", r.linkId())
                                .headers(h -> h.setBasicAuth(keys.keyId(), keys.secret())).retrieve().body(JsonNode.class));
            } catch (RestClientException refused) {
                seen = fetch(tenantId, r); // paid or ended a moment ago
            }
            return save(tenantId, r, seen);
        } catch (RestClientException e) {
            throw unavailable();
        }
    }

    private Seen link(PaymentGatewayService.Keys keys, UUID id, BigDecimal amount) {
        return seen(gateway.http().post().uri("/payment_links").headers(h -> h.setBasicAuth(keys.keyId(), keys.secret()))
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("amount", amount.movePointRight(2).longValueExact(), "currency", "INR",
                        "accept_partial", false, "description", "Pharmacy bill",
                        "reference_id", id.toString().replace("-", ""),
                        "expire_by", clock.instant().plus(life).getEpochSecond(),
                        "options", Map.of("checkout", Map.of("method",
                                Map.of("upi", true, "card", false, "netbanking", false, "wallet", false)))))
                .retrieve().body(JsonNode.class));
    }

    /** Null when Razorpay refuses it (QR Codes are switched on per account, on request) or its picture can't be shown. */
    private Seen upiQr(PaymentGatewayService.Keys keys, UUID id, BigDecimal amount) {
        JsonNode qr;
        try {
            qr = gateway.http().post().uri(QR).headers(h -> h.setBasicAuth(keys.keyId(), keys.secret()))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("type", "upi_qr", "usage", "single_use", "fixed_amount", true, "name", "Pharmacy bill",
                            "payment_amount", amount.movePointRight(2).longValueExact(),
                            "close_by", clock.instant().plus(life).getEpochSecond(),
                            "notes", Map.of("request", id.toString())))
                    .retrieve().body(JsonNode.class);
        } catch (HttpClientErrorException refused) {
            log.info("Razorpay refused a UPI QR ({}); using a payment link", refused.getStatusCode());
            return null;
        }
        if (qr == null || qr.path("id").asString("").isEmpty()) {
            return null;
        }
        String qrId = qr.path("id").asString();
        String content = qr.path("image_content").asString("");
        String shown = content.startsWith("upi://") && content.length() <= 500 ? content : qr.path("image_url").asString("");
        if (picture(shown) == null && !shown.startsWith("upi://")) {
            closeQr(keys, qrId);
            return null;
        }
        return new Seen("UPI_QR", qrId, shown, "WAITING", null, null);
    }

    private JsonNode closeQr(PaymentGatewayService.Keys keys, String qrId) {
        return gateway.http().post().uri(QR + "/{id}/close", qrId)
                .headers(h -> h.setBasicAuth(keys.keyId(), keys.secret())).retrieve().body(JsonNode.class);
    }

    /** Razorpay's picture of the QR as a data URI, so the browser loads nothing from outside. Null when it can't be used. */
    private String picture(String url) {
        try {
            URI uri = URI.create(url);
            if (uri.getHost() == null || imageHosts.stream().noneMatch(uri.getHost()::equals)) {
                return null;
            }
            var res = pictures.get().uri(uri).retrieve().toEntity(byte[].class);
            MediaType type = res.getHeaders().getContentType();
            byte[] body = res.getBody();
            if (type == null || !(MediaType.IMAGE_PNG.isCompatibleWith(type) || MediaType.IMAGE_JPEG.isCompatibleWith(type))
                    || body == null || body.length == 0 || body.length > MAX_PICTURE) {
                return null;
            }
            return "data:" + type.getType() + "/" + type.getSubtype() + ";base64," + Base64.getEncoder().encodeToString(body);
        } catch (IllegalArgumentException | RestClientException e) {
            return null;
        }
    }

    private Seen fetch(UUID tenantId, Request r) {
        var keys = gateway.keys(tenantId);
        if ("UPI_QR".equals(r.kind())) {
            return seenQr(keys, r, gateway.http().get().uri(QR + "/{id}", r.linkId())
                    .headers(h -> h.setBasicAuth(keys.keyId(), keys.secret())).retrieve().body(JsonNode.class));
        }
        return seen(gateway.http().get().uri("/payment_links/{id}", r.linkId())
                .headers(h -> h.setBasicAuth(keys.keyId(), keys.secret())).retrieve().body(JsonNode.class));
    }

    /** Paid only with a captured payment of the whole amount; money seen but not captured yet keeps waiting. */
    private Seen seenQr(PaymentGatewayService.Keys keys, Request r, JsonNode qr) {
        if (qr == null || qr.path("id").asString("").isEmpty()) {
            return null;
        }
        String id = qr.path("id").asString();
        String reason = qr.path("close_reason").asString("");
        if (qr.path("payments_amount_received").asLong(0) > 0 || "paid".equals(reason)) {
            JsonNode paid = gateway.http().get().uri(QR + "/{id}/payments", id)
                    .headers(h -> h.setBasicAuth(keys.keyId(), keys.secret())).retrieve().body(JsonNode.class);
            for (JsonNode p : paid == null ? List.<JsonNode>of() : paid.path("items")) {
                if ("captured".equals(p.path("status").asString(""))
                        && p.path("amount").asLong() == r.amount().movePointRight(2).longValueExact()) {
                    return new Seen("UPI_QR", id, r.url(), "PAID", p.path("id").asString(),
                            Instant.ofEpochSecond(p.path("created_at").asLong()));
                }
            }
            return new Seen("UPI_QR", id, r.url(), "WAITING", null, null);
        }
        String status = !"closed".equals(qr.path("status").asString("")) ? "WAITING"
                : "on_demand".equals(reason) ? "CANCELLED" : "EXPIRED";
        return new Seen("UPI_QR", id, r.url(), status, null, null);
    }

    private View save(UUID tenantId, Request r, Seen seen) {
        if (seen == null) {
            throw unavailable();
        }
        tx.executeWithoutResult(s -> {
            boolean moved = requests.move(tenantId, r.id(), seen.status(), null, null, null, seen.paymentId(), seen.paidAt(),
                    TenantContext.userId().orElse(null), clock.instant());
            if (moved && seen.paymentId() != null) {
                bills.paid(tenantId, seen.paymentId());
            }
            if (moved) {
                audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.CUSTOMER_RECEIPT, r.id(),
                        "PAID".equals(seen.status())
                                ? "Razorpay confirmed a counter payment of " + r.amount().toPlainString()
                                : "Counter payment through Razorpay ended: " + seen.status()));
            }
        });
        return view(tenantId, r.id());
    }

    /** Null when the answer is not a payment link. A link counts as paid only with its captured payment. */
    private static Seen seen(JsonNode link) {
        if (link == null || link.path("id").asString("").isEmpty() || link.path("short_url").asString("").isEmpty()) {
            return null;
        }
        String id = link.path("id").asString();
        String url = link.path("short_url").asString();
        for (JsonNode p : link.path("payments")) {
            if ("paid".equals(link.path("status").asString("")) && "captured".equals(p.path("status").asString(""))) {
                return new Seen("LINK", id, url, "PAID", p.path("payment_id").asString(),
                        Instant.ofEpochSecond(p.path("created_at").asLong()));
            }
        }
        String status = switch (link.path("status").asString("")) {
            case "cancelled" -> "CANCELLED";
            case "expired" -> "EXPIRED";
            default -> "WAITING";
        };
        return new Seen("LINK", id, url, status, null, null);
    }

    private View replay(UUID tenantId, String key, UUID branchId, BigDecimal amount) {
        Request r = tx.execute(s -> requests.byKey(tenantId, key)).orElseThrow();
        if (!r.branchId().equals(branchId) || r.amount().compareTo(amount) != 0) {
            throw new MarunthagamException(HttpStatus.UNPROCESSABLE_ENTITY, "COMMON_IDEMPOTENCY_MISMATCH",
                    "This request was already used for another payment.");
        }
        if ("FAILED".equals(r.status())) {
            throw unavailable();
        }
        if ("STARTING".equals(r.status())) {
            throw new MarunthagamException(HttpStatus.CONFLICT, "PAYMENT_REQUEST_IN_PROGRESS",
                    "The QR is still being made. Try again.");
        }
        return shown(view(r));
    }

    private View shown(View v) {
        return "UPI_QR".equals(v.kind()) && !v.url().startsWith("upi://")
                ? new View(v.id(), v.amount(), v.kind(), v.url(), picture(v.url()), v.status(), v.paymentId(), v.paidAt()) : v;
    }

    private void requireBranch(UUID tenantId, UUID userId, UUID branchId) {
        List<UUID> all = branches.branches(tenantId).stream().map(BranchSummary::id).toList();
        if (!all.contains(branchId) || !branchAccess.usable(tenantId, userId, all).contains(branchId)) {
            throw new MarunthagamException(HttpStatus.NOT_FOUND, "PAYMENT_BRANCH_NOT_FOUND",
                    "Choose one of the branches you work at.").setProperty("field", "branchId");
        }
    }

    private boolean isPractice(UUID tenantId) {
        return practice.isPractice(tenantId);
    }

    private Request own(UUID tenantId, UUID id) {
        Request r = tx.execute(s -> requests.find(tenantId, id)).orElseThrow(() -> new MarunthagamException(
                HttpStatus.NOT_FOUND, "PAYMENT_REQUEST_NOT_FOUND", "That payment was not found."));
        requireBranch(tenantId, TenantContext.userId().orElseThrow(), r.branchId());
        return r;
    }

    private View view(UUID tenantId, UUID id) {
        return view(tx.execute(s -> requests.find(tenantId, id)).orElseThrow());
    }

    private static View view(Request r) {
        return new View(r.id(), r.amount().toPlainString(), r.kind(), r.url(), null, r.status(), r.paymentId(), r.paidAt());
    }

    static MarunthagamException unavailable() {
        return new MarunthagamException(HttpStatus.BAD_GATEWAY, "PAYMENT_GATEWAY_UNAVAILABLE",
                "Razorpay refused the request or could not be reached. Test the keys in Integrations, or try again.");
    }
}
