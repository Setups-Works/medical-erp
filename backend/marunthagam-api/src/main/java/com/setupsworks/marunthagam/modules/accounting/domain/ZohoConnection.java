package com.setupsworks.marunthagam.modules.accounting.domain;

import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.crypto.SensitiveFieldCipher;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;

import org.hibernate.annotations.DynamicUpdate;
import org.springframework.data.domain.Persistable;

/**
 * A business's sign-in to Zoho Books (INT-15); the secrets are sealed. Key rotation rewrites the wrapped key with its own
 * SQL, so only changed columns are written here.
 */
@Entity
@DynamicUpdate
@Table(name = "zoho_connection")
public class ZohoConnection implements Persistable<UUID> {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "organisation_id", nullable = false)
    private String organisationId;

    @Column(name = "client_id", nullable = false)
    private String clientId;

    @Column(name = "secret_ciphertext", nullable = false)
    private byte[] ciphertext;

    @Column(name = "secret_nonce", nullable = false)
    private byte[] nonce;

    @Column(name = "wrapped_data_key", nullable = false)
    private byte[] wrappedKey;

    @Column(name = "wrapping_key_id", nullable = false)
    private String keyId;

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

    @Transient
    private boolean unsaved;

    protected ZohoConnection() {
    }

    public ZohoConnection(UUID id, UUID tenantId) {
        this.id = id;
        this.tenantId = tenantId;
        this.unsaved = true;
    }

    /** New sign-in details; what went wrong with the old ones no longer matters. */
    public void connect(String organisationId, String clientId, SensitiveFieldCipher.Sealed secrets, boolean enabled,
            UUID by, Instant now) {
        this.organisationId = organisationId;
        this.clientId = clientId;
        this.ciphertext = secrets.ciphertext();
        this.nonce = secrets.nonce();
        this.wrappedKey = secrets.wrappedKey();
        this.keyId = secrets.keyId();
        this.enabled = enabled;
        this.lastError = null;
        this.updatedAt = now;
        this.updatedBy = by;
    }

    public void succeeded(Instant now) {
        lastError = null;
        lastOkAt = now;
    }

    public void failed(String error) {
        lastError = error;
    }

    @PostPersist
    void saved() {
        unsaved = false;
    }

    @Override
    public boolean isNew() {
        return unsaved;
    }

    @Override
    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public String getOrganisationId() {
        return organisationId;
    }

    public String getClientId() {
        return clientId;
    }

    public byte[] getCiphertext() {
        return ciphertext;
    }

    public byte[] getNonce() {
        return nonce;
    }

    public byte[] getWrappedKey() {
        return wrappedKey;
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
