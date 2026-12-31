package com.setupsworks.marunthagam.modules.payment.domain;

import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.crypto.SensitiveFieldCipher;
import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import org.hibernate.annotations.DynamicUpdate;

/** Where the provider tells a business about its payments. The id is in the address, so it is random, not time-ordered. */
@Entity
@DynamicUpdate
@Table(name = "payment_gateway_webhook")
public class PaymentGatewayWebhook extends TenantScopedEntity {

    @Embedded
    private GatewaySecret secret;

    @Column(name = "last_event_at")
    private Instant lastEventAt;

    protected PaymentGatewayWebhook() {
    }

    public PaymentGatewayWebhook(UUID tenantId, String secret, SensitiveFieldCipher cipher, UUID by, Instant now) {
        super(UUID.randomUUID(), tenantId, by, now);
        this.secret = GatewaySecret.seal(cipher, tenantId, getId(), secret);
    }

    public void replaceSecret(String secret, SensitiveFieldCipher cipher, UUID by, Instant now) {
        this.secret = GatewaySecret.seal(cipher, getTenantId(), getId(), secret);
        this.lastEventAt = null;
        touched(by, now);
    }

    public String openSecret(SensitiveFieldCipher cipher) {
        return secret.open(cipher, getTenantId(), getId());
    }

    public Instant getLastEventAt() {
        return lastEventAt;
    }
}
