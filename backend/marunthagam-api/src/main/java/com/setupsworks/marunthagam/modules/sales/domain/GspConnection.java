package com.setupsworks.marunthagam.modules.sales.domain;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.AttributeOverride;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** The business's own GSP / IRP account (INT-01), one per business. The key and the extra headers' values are sealed together. */
@Entity
@Table(name = "gsp_connection")
@AttributeOverride(name = "id", column = @Column(name = "tenant_id"))
@AttributeOverride(name = "tenantId", column = @Column(name = "tenant_id", insertable = false, updatable = false))
public class GspConnection extends TenantScopedEntity {

    /** Where the calls go. */
    public record Addresses(String einvoice, String eway, String cancel) {
    }

    /** The header the key goes in, the other headers' names, and the sealed values. */
    public record Access(String authHeader, List<String> extraHeaders, byte[] cipher, byte[] nonce, byte[] wrappedKey, String keyId) {
    }

    @Column(name = "einvoice_url", nullable = false)
    private String einvoiceUrl;

    @Column(name = "eway_url")
    private String ewayUrl;

    @Column(name = "cancel_url")
    private String cancelUrl;

    @Column(name = "auth_header", nullable = false)
    private String authHeader;

    @Column(name = "secret_cipher", nullable = false)
    private byte[] secretCipher;

    @Column(name = "secret_nonce", nullable = false)
    private byte[] secretNonce;

    @Column(name = "wrapped_data_key", nullable = false)
    private byte[] wrappedKey;

    @Column(name = "wrapping_key_id", nullable = false)
    private String keyId;

    @Column(name = "last_ok_at")
    private Instant lastOkAt;

    @Column(name = "last_error")
    private String lastError;

    @Column(name = "last_error_at")
    private Instant lastErrorAt;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "extra_headers", nullable = false)
    private List<String> extraHeaders;

    protected GspConnection() {
    }

    public GspConnection(UUID tenantId, Addresses addresses, Access access, UUID by, Instant now) {
        super(tenantId, tenantId, by, now);
        write(addresses, access);
    }

    /** What the last call answered is about the old account, so it goes. */
    public void change(Addresses addresses, Access access, UUID by, Instant now) {
        touched(by, now);
        write(addresses, access);
        this.lastOkAt = null;
        this.lastError = null;
        this.lastErrorAt = null;
    }

    private void write(Addresses addresses, Access access) {
        this.einvoiceUrl = addresses.einvoice();
        this.ewayUrl = addresses.eway();
        this.cancelUrl = addresses.cancel();
        this.authHeader = access.authHeader();
        this.extraHeaders = access.extraHeaders();
        this.secretCipher = access.cipher();
        this.secretNonce = access.nonce();
        this.wrappedKey = access.wrappedKey();
        this.keyId = access.keyId();
    }

    /** Whether a saved key may be used again: it is never sent to a new address without being typed again. */
    public boolean goesTo(Addresses addresses) {
        return addresses.equals(new Addresses(einvoiceUrl, ewayUrl, cancelUrl));
    }

    public List<String> getExtraHeaders() {
        return extraHeaders;
    }

    public String getEinvoiceUrl() {
        return einvoiceUrl;
    }

    public String getEwayUrl() {
        return ewayUrl;
    }

    public String getCancelUrl() {
        return cancelUrl;
    }

    public String getAuthHeader() {
        return authHeader;
    }

    public byte[] getSecretCipher() {
        return secretCipher;
    }

    public byte[] getSecretNonce() {
        return secretNonce;
    }

    public byte[] getWrappedKey() {
        return wrappedKey;
    }

    public String getKeyId() {
        return keyId;
    }

    public Instant getLastOkAt() {
        return lastOkAt;
    }

    public String getLastError() {
        return lastError;
    }

    public Instant getLastErrorAt() {
        return lastErrorAt;
    }
}
