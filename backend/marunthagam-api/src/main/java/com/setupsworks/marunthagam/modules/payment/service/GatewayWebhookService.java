package com.setupsworks.marunthagam.modules.payment.service;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import com.setupsworks.marunthagam.common.crypto.SensitiveFieldCipher;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.payment.domain.PaymentGatewayWebhook;
import com.setupsworks.marunthagam.modules.payment.dto.response.PaymentGatewayWebhookResponse;
import com.setupsworks.marunthagam.modules.payment.repository.OnlinePaymentRequestRepository;
import com.setupsworks.marunthagam.modules.payment.repository.PaymentGatewayWebhookRepository;
import com.setupsworks.marunthagam.security.TenantContext;

import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * POS-08: Razorpay calls us when a payment or refund moves. A good signature only tells us WHICH one to read back from
 * Razorpay: nothing in the message itself is trusted, so it shares one path with the counter's own check and can't settle
 * anything twice.
 */
@Service
public class GatewayWebhookService {

    private static final int MAX_BODY = 262_144;

    private final PaymentGatewayWebhookRepository webhooks;
    private final SensitiveFieldCipher cipher;
    private final PaymentGatewayService gateway;
    private final OnlinePaymentRequestRepository requests;
    private final CounterPaymentService payments;
    private final GatewayPaymentService refunds;
    private final AuditRecorder audit;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final ObjectMapper json;
    private final SecureRandom random = new SecureRandom();

    GatewayWebhookService(PaymentGatewayWebhookRepository webhooks, SensitiveFieldCipher cipher,
            PaymentGatewayService gateway, OnlinePaymentRequestRepository requests, CounterPaymentService payments,
            GatewayPaymentService refunds, AuditRecorder audit, PlatformTransactionManager manager, Clock clock,
            ObjectMapper json) {
        this.webhooks = webhooks;
        this.cipher = cipher;
        this.gateway = gateway;
        this.requests = requests;
        this.payments = payments;
        this.refunds = refunds;
        this.audit = audit;
        this.tx = new TransactionTemplate(manager);
        this.clock = clock;
        this.json = json;
    }

    static String path(UUID id) {
        return "/api/v1/public/payment-gateway/" + id + "/webhook";
    }

    /** The address and a new secret for it; the secret is in this answer only. */
    public PaymentGatewayWebhookResponse make() {
        UUID tenantId = TenantContext.requireTenantId();
        gateway.keys(tenantId); // 409 until the keys are saved
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String secret = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        return tx.execute(s -> {
            requests.lock("payment_gateway_webhook:" + tenantId);
            UUID by = TenantContext.userId().orElse(null);
            Instant now = clock.instant();
            PaymentGatewayWebhook hook = webhooks.findByTenantId(tenantId).orElse(null);
            if (hook == null) {
                hook = new PaymentGatewayWebhook(tenantId, secret, cipher, by, now);
            } else {
                hook.replaceSecret(secret, cipher, by, now);
            }
            webhooks.saveAndFlush(hook);
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SETTINGS, hook.getId(),
                    "Made a new address secret for payment updates from Razorpay"));
            return new PaymentGatewayWebhookResponse(path(hook.getId()), secret);
        });
    }

    /** False when the address or the signature is not ours; both answer the same, so nothing can be guessed. */
    public boolean receive(UUID hookId, byte[] body, String signature) {
        if (signature == null || body.length > MAX_BODY) {
            return false;
        }
        // Nobody is signed in: the unguessable id in the address names the business.
        PaymentGatewayWebhook hook = TenantContext.callAsSystem(() -> webhooks.findById(hookId).orElse(null));
        if (hook == null || !MessageDigest.isEqual(sign(hook.openSecret(cipher), body),
                signature.getBytes(StandardCharsets.UTF_8))) {
            return false;
        }
        JsonNode payload;
        try {
            payload = json.readTree(body).path("payload");
        } catch (JacksonException e) {
            throw PaymentErrors.invalid("PAYMENT_WEBHOOK_INVALID", "The message is not JSON.");
        }
        UUID tenantId = hook.getTenantId();
        TenantContext.callAs(tenantId, null, () -> {
            tx.executeWithoutResult(s -> webhooks.called(tenantId, hookId, clock.instant()));
            String refund = id(payload, "refund");
            String asked = id(payload, "payment_link").isEmpty() ? id(payload, "qr_code") : id(payload, "payment_link");
            // Anything we did not ask for (the business's own links, other events) is accepted and ignored.
            if (!refund.isEmpty()) {
                refunds.seen(tenantId, refund);
            } else if (!asked.isEmpty()) {
                tx.execute(s -> requests.findFirstByTenantIdAndLinkId(tenantId, asked))
                        .ifPresent(r -> payments.sync(tenantId, r));
            }
            return null;
        });
        return true;
    }

    private static String id(JsonNode payload, String entity) {
        return payload.path(entity).path("entity").path("id").asString("");
    }

    private static byte[] sign(String secret, byte[] body) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(body)).getBytes(StandardCharsets.US_ASCII);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
