package com.setupsworks.marunthagam.modules.compliance.domain;

import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.AttributeOverride;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** A retail customer's sealed health profile and the consent it is kept under. One per customer. */
@Entity
@Table(name = "customer_health")
public class CustomerHealth extends TenantScopedEntity {

    @Column(name = "party_id", nullable = false, updatable = false)
    private UUID partyId;

    @Embedded
    @AttributeOverride(name = "ciphertext", column = @Column(name = "payload_ciphertext", nullable = false))
    @AttributeOverride(name = "nonce", column = @Column(name = "payload_nonce", nullable = false))
    @AttributeOverride(name = "wrappedKey", column = @Column(name = "wrapped_data_key", nullable = false))
    @AttributeOverride(name = "keyId", column = @Column(name = "wrapping_key_id", nullable = false))
    private SealedText payload;

    @Column(name = "consent_at")
    private Instant consentAt;

    @Column(name = "consent_by")
    private UUID consentBy;

    @Column(name = "consent_version")
    private String consentVersion;

    protected CustomerHealth() {
    }

    public CustomerHealth(UUID tenantId, UUID partyId, UUID by, Instant now) {
        super(tenantId, by, now);
        this.partyId = partyId;
    }

    /** Replaces the sealed profile. */
    public void keep(SealedText sealed, UUID by, Instant now) {
        this.payload = sealed;
        touched(by, now);
    }

    /** Records the consent given now; one given before is never replaced. */
    public void consented(String version, UUID by, Instant now) {
        if (consentAt == null) {
            this.consentAt = now;
            this.consentBy = by;
            this.consentVersion = version;
        }
    }

    public boolean hasConsent() {
        return consentAt != null;
    }

    public UUID getPartyId() {
        return partyId;
    }

    public SealedText getPayload() {
        return payload;
    }

    public Instant getConsentAt() {
        return consentAt;
    }

    public String getConsentVersion() {
        return consentVersion;
    }
}
