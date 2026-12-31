package com.setupsworks.marunthagam.modules.payment.domain;

import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.crypto.SensitiveFieldCipher;

import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.DynamicUpdate;

/**
 * A business's own payment provider account (ADM-01), one per business. Only changed columns are written, so noting a
 * test never puts back a wrapped key that key rotation has just replaced.
 */
@Entity
@DynamicUpdate
@Table(name = "payment_gateway_connection")
public class PaymentGatewayConnection {

    private static final String RAZORPAY = "RAZORPAY";

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(nullable = false, updatable = false)
    private String provider;

    @Column(name = "key_id", nullable = false)
    private String keyId;

    @Embedded
    private GatewaySecret secret;

    @Column(nullable = false)
    private boolean enabled;

    @Column(name = "last_ok_at")
    private Instant lastOkAt;

    @Column(name = "last_error")
    private String lastError;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "updated_by")
    private UUID updatedBy;

    protected PaymentGatewayConnection() {
    }

    public PaymentGatewayConnection(UUID tenantId) {
        this.id = UUID.randomUUID();
        this.tenantId = tenantId;
        this.provider = RAZORPAY;
    }

    /** New keys: what is known about the old ones no longer counts. */
    public void connect(String keyId, String keySecret, SensitiveFieldCipher cipher, boolean enabled, UUID by,
            Instant now) {
        this.keyId = keyId;
        this.secret = GatewaySecret.seal(cipher, tenantId, id, keySecret);
        this.enabled = enabled;
        this.lastOkAt = null;
        this.lastError = null;
        this.updatedAt = now;
        this.updatedBy = by;
    }

    public void worked(Instant now) {
        this.lastOkAt = now;
        this.lastError = null;
    }

    public void failed(String error) {
        this.lastError = error;
    }

    public String openSecret(SensitiveFieldCipher cipher) {
        return secret.open(cipher, tenantId, id);
    }

    public UUID getId() {
        return id;
    }

    public String getKeyId() {
        return keyId;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public Instant getLastOkAt() {
        return lastOkAt;
    }

    public String getLastError() {
        return lastError;
    }
}
