package com.setupsworks.marunthagam.modules.payment.service;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClient;

import com.setupsworks.marunthagam.common.crypto.SensitiveFieldCipher;
import com.setupsworks.marunthagam.common.error.MarunthagamException;
import com.setupsworks.marunthagam.modules.audit.api.AuditAction;
import com.setupsworks.marunthagam.modules.audit.api.AuditEntity;
import com.setupsworks.marunthagam.modules.audit.api.AuditEvent;
import com.setupsworks.marunthagam.modules.audit.api.AuditRecorder;
import com.setupsworks.marunthagam.security.PermissionChecker;
import com.setupsworks.marunthagam.security.TenantContext;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** ADM-01: connect and test the business's own payment-link provider. The counter's links are CounterPaymentService's. */
@Service
public class PaymentGatewayService {

    public static final String MANAGE = "payment.gateway.manage";

    @Schema(name = "PaymentGateway")
    public record Status(boolean connected, boolean enabled, String keyId, Instant lastOkAt, String lastError,
            @Schema(description = "Path Razorpay calls about payments; null until switched on") String webhookPath,
            @Schema(description = "When Razorpay last called with a good signature") Instant webhookLastAt) {
    }

    @Schema(name = "PaymentGatewayRequest")
    public record Connect(@NotBlank @Pattern(regexp = "rzp_(test|live)_[A-Za-z0-9]{6,40}") String keyId,
            @NotBlank @Size(max = 200) String keySecret, boolean enabled) {
    }

    private final JdbcTemplate jdbc;
    private final SensitiveFieldCipher cipher;
    private final PermissionChecker permissions;
    private final AuditRecorder audit;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final RestClient http;

    PaymentGatewayService(JdbcTemplate jdbc, SensitiveFieldCipher cipher, PermissionChecker permissions,
            AuditRecorder audit, PlatformTransactionManager manager, Clock clock,
            @Value("${meno.payment.gateway.api-url:https://api.razorpay.com/v1}") String apiUrl) {
        this.jdbc = jdbc;
        this.cipher = cipher;
        this.permissions = permissions;
        this.audit = audit;
        this.tx = new TransactionTemplate(manager);
        this.clock = clock;
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));
        factory.setReadTimeout(Duration.ofSeconds(10));
        this.http = RestClient.builder().baseUrl(apiUrl).requestFactory(factory).build();
    }

    public Status status() {
        permissions.require(MANAGE);
        return read(TenantContext.requireTenantId());
    }

    /** No permission check: the caller has made its own. */
    Status read(UUID tenantId) {
        return tx.execute(s -> jdbc.query("""
                select c.*, w.id as webhook_id, w.last_event_at from payment_gateway_connection c
                left join payment_gateway_webhook w on w.tenant_id = c.tenant_id where c.tenant_id = ?""", (rs, i) -> {
            Timestamp ok = rs.getTimestamp("last_ok_at");
            Timestamp called = rs.getTimestamp("last_event_at");
            UUID hook = rs.getObject("webhook_id", UUID.class);
            return new Status(true, rs.getBoolean("enabled"), rs.getString("key_id"),
                    ok == null ? null : ok.toInstant(), rs.getString("last_error"),
                    hook == null ? null : GatewayWebhookService.path(hook), called == null ? null : called.toInstant());
        }, tenantId).stream().findFirst().orElse(new Status(false, false, null, null, null, null, null)));
    }

    public Status connect(Connect in) {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        tx.executeWithoutResult(s -> {
            UUID id = jdbc.query("select id from payment_gateway_connection where tenant_id = ?",
                    (rs, i) -> rs.getObject("id", UUID.class), tenantId).stream().findFirst().orElseGet(UUID::randomUUID);
            var sealed = cipher.seal(tenantId, id, in.keySecret().strip());
            jdbc.update("""
                    insert into payment_gateway_connection (id, tenant_id, provider, key_id, secret_ciphertext,
                        secret_nonce, wrapped_data_key, wrapping_key_id, enabled, updated_at, updated_by)
                    values (?, ?, 'RAZORPAY', ?, ?, ?, ?, ?, ?, ?, ?)
                    on conflict (tenant_id) do update set key_id = excluded.key_id,
                        secret_ciphertext = excluded.secret_ciphertext, secret_nonce = excluded.secret_nonce,
                        wrapped_data_key = excluded.wrapped_data_key, wrapping_key_id = excluded.wrapping_key_id,
                        enabled = excluded.enabled, last_error = null, last_ok_at = null,
                        updated_at = excluded.updated_at, updated_by = excluded.updated_by""",
                    id, tenantId, in.keyId(), sealed.ciphertext(), sealed.nonce(), sealed.wrappedKey(), sealed.keyId(),
                    in.enabled(), Timestamp.from(clock.instant()), TenantContext.userId().orElse(null));
            audit.record(AuditEvent.of(AuditAction.UPDATE, AuditEntity.SETTINGS, id,
                    "Changed the payment link connection"));
        });
        return read(tenantId);
    }

    record Keys(String keyId, String secret) {
    }

    RestClient http() {
        return http;
    }

    /** The saved keys, opened. Never returned, logged or audited. */
    Keys keys(UUID tenantId) {
        return tx.execute(s -> jdbc.query("select * from payment_gateway_connection where tenant_id = ?",
                (rs, i) -> new Keys(rs.getString("key_id"), cipher.open(tenantId, rs.getObject("id", UUID.class),
                        rs.getBytes("secret_ciphertext"), rs.getBytes("secret_nonce"),
                        rs.getBytes("wrapped_data_key"), rs.getString("wrapping_key_id"))),
                tenantId).stream().findFirst().orElseThrow(() -> new MarunthagamException(HttpStatus.CONFLICT,
                        "PAYMENT_GATEWAY_NOT_CONNECTED", "Save the keys first.")));
    }

    /** Lists one payment link with the saved keys. Nothing is created. */
    public Status test() {
        permissions.require(MANAGE);
        UUID tenantId = TenantContext.requireTenantId();
        Keys keys = keys(tenantId);
        String error = null;
        try {
            http.get().uri("/payment_links?count=1").headers(h -> h.setBasicAuth(keys.keyId(), keys.secret()))
                    .retrieve().toBodilessEntity();
        } catch (RuntimeException e) {
            error = "The payment provider refused these keys or could not be reached.";
        }
        String failed = error;
        tx.executeWithoutResult(s -> jdbc.update("""
                update payment_gateway_connection set last_error = ?, last_ok_at = coalesce(?, last_ok_at)
                 where tenant_id = ?""", failed, failed == null ? Timestamp.from(clock.instant()) : null, tenantId));
        return read(tenantId);
    }
}
