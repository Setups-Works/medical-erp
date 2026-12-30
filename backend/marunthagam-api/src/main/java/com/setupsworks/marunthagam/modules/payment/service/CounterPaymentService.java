package com.setupsworks.marunthagam.modules.payment.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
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
 * POS-08: asks for a bill's amount through the business's own Razorpay account. A payment link that offers UPI only is
 * shown as a QR at the counter; "paid" comes only from what Razorpay answers when the link is read back. Nothing is
 * posted here: the bill carries the payment id as its reference. No database transaction is open while Razorpay is called.
 */
@Service
public class CounterPaymentService {

    private static final String BILL = "sales.bill.create";
    /** Razorpay refuses a link that ends in less than 15 minutes. */
    private static final int SHORTEST_MINUTES = 16;

    @Schema(name = "CounterGateway")
    public record Ready(boolean ready, boolean testMode) {
    }

    @Schema(name = "CounterPaymentRequest")
    public record Ask(@NotNull UUID branchId,
            @NotNull @Pattern(regexp = "\\d{1,9}(\\.\\d{1,2})?", message = "Enter an amount with up to 2 decimals.") String amount) {
    }

    /** status: WAITING, PAID, CANCELLED or EXPIRED. */
    @Schema(name = "CounterPayment")
    public record View(UUID id, String amount, String url, String status, String paymentId, Instant paidAt) {
    }

    private record Seen(String linkId, String url, String status, String paymentId, Instant paidAt) {
    }

    private final PaymentGatewayService gateway;
    private final PaymentGatewayRequestStore requests;
    private final BranchDirectory branches;
    private final BranchAccess branchAccess;
    private final PracticeCompanies practice;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final Duration life;

    CounterPaymentService(PaymentGatewayService gateway, PaymentGatewayRequestStore requests, BranchDirectory branches,
            BranchAccess branchAccess, PracticeCompanies practice, PermissionChecker permissions, AuditRecorder audit,
            PlatformTransactionManager manager, Clock clock,
            @Value("${meno.payment.gateway.request-minutes:20}") int minutes) {
        this.gateway = gateway;
        this.requests = requests;
        this.branches = branches;
        this.branchAccess = branchAccess;
        this.practice = practice;
        this.permissions = permissions;
        this.audit = audit;
        this.tx = new TransactionTemplate(manager);
        this.clock = clock;
        this.life = Duration.ofMinutes(Math.max(SHORTEST_MINUTES, minutes));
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
            made = seen(gateway.http().post().uri("/payment_links").headers(h -> h.setBasicAuth(keys.keyId(), keys.secret()))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("amount", amount.movePointRight(2).longValueExact(), "currency", "INR",
                            "accept_partial", false, "description", "Pharmacy bill",
                            "reference_id", id.toString().replace("-", ""),
                            "expire_by", clock.instant().plus(life).getEpochSecond(),
                            "options", Map.of("checkout", Map.of("method",
                                    Map.of("upi", true, "card", false, "netbanking", false, "wallet", false)))))
                    .retrieve().body(JsonNode.class));
        } catch (RestClientException e) {
            made = null;
        }
        if (made == null) {
            // A link Razorpay made without our seeing the answer was never shown to anyone, and ends by itself.
            tx.executeWithoutResult(s -> requests.move(tenantId, id, "FAILED", null, null, null, null, userId, clock.instant()));
            throw unavailable();
        }
        Seen link = made;
        tx.executeWithoutResult(s -> {
            requests.move(tenantId, id, link.status(), link.linkId(), link.url(), link.paymentId(), link.paidAt(), userId,
                    clock.instant());
            audit.record(AuditEvent.of(AuditAction.CREATE, AuditEntity.CUSTOMER_RECEIPT, id,
                    "Asked for a counter payment of " + amount.toPlainString() + " through Razorpay"));
        });
        return view(tenantId, id);
    }

    /** Reads the link back from Razorpay. */
    public View check(UUID id) {
        permissions.require(BILL);
        UUID tenantId = TenantContext.requireTenantId();
        Request r = own(tenantId, id);
        if (!"WAITING".equals(r.status())) {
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
                seen = seen(gateway.http().post().uri("/payment_links/{id}/cancel", r.linkId())
                        .headers(h -> h.setBasicAuth(keys.keyId(), keys.secret())).retrieve().body(JsonNode.class));
            } catch (RestClientException refused) {
                seen = fetch(tenantId, r); // paid or ended a moment ago
            }
            return save(tenantId, r, seen);
        } catch (RestClientException e) {
            throw unavailable();
        }
    }

    private Seen fetch(UUID tenantId, Request r) {
        var keys = gateway.keys(tenantId);
        return seen(gateway.http().get().uri("/payment_links/{id}", r.linkId())
                .headers(h -> h.setBasicAuth(keys.keyId(), keys.secret())).retrieve().body(JsonNode.class));
    }

    private View save(UUID tenantId, Request r, Seen seen) {
        if (seen == null) {
            throw unavailable();
        }
        tx.executeWithoutResult(s -> {
            boolean moved = requests.move(tenantId, r.id(), seen.status(), null, null, seen.paymentId(), seen.paidAt(),
                    TenantContext.userId().orElseThrow(), clock.instant());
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
                return new Seen(id, url, "PAID", p.path("payment_id").asString(),
                        Instant.ofEpochSecond(p.path("created_at").asLong()));
            }
        }
        String status = switch (link.path("status").asString("")) {
            case "cancelled" -> "CANCELLED";
            case "expired" -> "EXPIRED";
            default -> "WAITING";
        };
        return new Seen(id, url, status, null, null);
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
        return view(r);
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
        return new View(r.id(), r.amount().toPlainString(), r.url(), r.status(), r.paymentId(), r.paidAt());
    }

    private static MarunthagamException unavailable() {
        return new MarunthagamException(HttpStatus.BAD_GATEWAY, "PAYMENT_GATEWAY_UNAVAILABLE",
                "Razorpay refused the request or could not be reached. Test the keys in Integrations, or try again.");
    }
}
