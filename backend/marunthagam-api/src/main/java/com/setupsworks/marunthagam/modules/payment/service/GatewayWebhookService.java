package com.setupsworks.marunthagam.modules.payment.service;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Clock;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.setupsworks.marunthagam.common.crypto.SensitiveFieldCipher;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.modules.payment.repository.PaymentGatewayRequestStore;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * POS-08: Razorpay calls us when a payment or refund moves. A good signature only tells us WHICH one to read back from Razorpay:
 * nothing in the message itself is trusted, so it shares one path with the counter's own check and can't settle anything twice.
 */
@Service
public class GatewayWebhookService {

    private static final int MAX_BODY = 262_144;

    /** {@code secret} is never shown again. */
    @Schema(name = "PaymentGatewayWebhook")
    public record Made(String path, String secret) {
    }

    private record Hook(UUID id, UUID tenantId, String secret) {
    }

    private final JdbcTemplate jdbc;
    private final SensitiveFieldCipher cipher;
    private final PaymentGatewayService gateway;
    private final PaymentGatewayRequestStore requests;
    private final CounterPaymentService payments;
    private final GatewayRefundService refunds;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final ObjectMapper json;
    private final SecureRandom random = new SecureRandom();

    GatewayWebhookService(JdbcTemplate jdbc, SensitiveFieldCipher cipher, PaymentGatewayService gateway,
            PaymentGatewayRequestStore requests, CounterPaymentService payments, GatewayRefundService refunds,
            PermissionChecker permissions, AuditRecorder audit, PlatformTransactionManager manager, Clock clock, ObjectMapper json) {
        this.jdbc = jdbc;
        this.cipher = cipher;
        this.gateway = gateway;
        this.requests = requests;
        this.payments = payments;
        this.refunds = refunds;
        this.permissions = permissions;
        this.audit = audit;
        this.tx = new TransactionTemplate(manager);
        this.clock = clock;
        this.json = json;
    }

    static String path(UUID id) {
        return "/api/v1/public/payment-gateway/" + id + "/webhook";
    }

    public Made make() {
        permissions.require(PaymentGatewayService.MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        gateway.keys(tenantId); // 409 until the keys are saved
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String secret = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        return tx.execute(s -> {
            UUID id = jdbc.queryForList("select id from payment_gateway_webhook where tenant_id = ?", UUID.class, tenantId)
                    .stream().findFirst().orElseGet(UUID::randomUUID);
            var sealed = cipher.seal(tenantId, id, secret);
            Timestamp now = Timestamp.from(clock.instant());
            UUID by = TenantContext.userId().orElse(null);
            jdbc.update("""
                    insert into payment_gateway_webhook (id, tenant_id, secret_ciphertext, secret_nonce, wrapped_data_key,
                        wrapping_key_id, created_at, created_by, updated_at, updated_by)
                    values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    on conflict (id) do update set secret_ciphertext = excluded.secret_ciphertext,
                        secret_nonce = excluded.secret_nonce, wrapped_data_key = excluded.wrapped_data_key,
                        wrapping_key_id = excluded.wrapping_key_id, last_event_at = null, updated_at = excluded.updated_at,
                        updated_by = excluded.updated_by, version = payment_gateway_webhook.version + 1""",
                    id, tenantId, sealed.ciphertext(), sealed.nonce(), sealed.wrappedKey(), sealed.keyId(), now, by, now, by);
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SETTINGS, id,
                    "Made a new address secret for payment updates from Razorpay"));
            return new Made(path(id), secret);
        });
    }

    /** False when the address or the signature is not ours; both answer the same, so nothing can be guessed. */
    public boolean receive(UUID hookId, byte[] body, String signature) {
        if (signature == null || body.length > MAX_BODY) {
            return false;
        }
        // Nobody is signed in: the unguessable id in the address names the business.
        Hook hook = TenantContext.callAsSystem(() -> jdbc.query("select * from payment_gateway_webhook where id = ?",
                (rs, i) -> new Hook(hookId, rs.getObject("tenant_id", UUID.class),
                        cipher.open(rs.getObject("tenant_id", UUID.class), hookId, rs.getBytes("secret_ciphertext"),
                                rs.getBytes("secret_nonce"), rs.getBytes("wrapped_data_key"), rs.getString("wrapping_key_id"))),
                hookId).stream().findFirst().orElse(null));
        if (hook == null || !MessageDigest.isEqual(sign(hook.secret(), body), signature.getBytes(StandardCharsets.UTF_8))) {
            return false;
        }
        JsonNode payload;
        try {
            payload = json.readTree(body).path("payload");
        } catch (JacksonException e) {
            throw new MarunthagamException(HttpStatus.BAD_REQUEST, "PAYMENT_WEBHOOK_INVALID", "The message is not JSON.");
        }
        UUID tenantId = hook.tenantId();
        TenantContext.callAs(tenantId, null, () -> {
            tx.executeWithoutResult(s -> jdbc.update("update payment_gateway_webhook set last_event_at = ? where tenant_id = ? and id = ?",
                    Timestamp.from(clock.instant()), tenantId, hookId));
            String refund = id(payload, "refund");
            String asked = id(payload, "payment_link").isEmpty() ? id(payload, "qr_code") : id(payload, "payment_link");
            // Anything we did not ask for (the business's own links, other events) is accepted and ignored.
            if (!refund.isEmpty()) {
                refunds.seen(tenantId, refund);
            } else if (!asked.isEmpty()) {
                tx.execute(s -> requests.byLink(tenantId, asked)).ifPresent(r -> payments.sync(tenantId, r));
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
