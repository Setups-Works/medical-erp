package com.setupsworks.marunthagam.modules.party.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/**
 * Leave for ONE bill to go above a customer's credit rules until a time (PTY-07). The bill that uses it uses it up
 * whole. Callers pass the database's time to {@link #isLive}, never the application's.
 */
@Entity
@Table(name = "credit_override")
public class CreditOverride extends TenantScopedEntity {

    private static final String ACTIVE = "ACTIVE";
    private static final String EXPIRED = "EXPIRED";

    @Column(name = "party_id", nullable = false, updatable = false)
    private UUID partyId;

    @Column(nullable = false, updatable = false, precision = 18, scale = 4)
    private BigDecimal amount;

    /** The whole amount while ACTIVE, else 0. */
    @Column(nullable = false, precision = 18, scale = 4)
    private BigDecimal remaining;

    @Column(name = "valid_until", nullable = false, updatable = false)
    private Instant validUntil;

    @Column(nullable = false, updatable = false)
    private String reason;

    @Column(nullable = false)
    private String status;

    @Column(name = "granted_by", nullable = false, updatable = false)
    private UUID grantedBy;

    @Column(name = "granted_at", nullable = false, updatable = false)
    private Instant grantedAt;

    @Column(name = "revoked_by")
    private UUID revokedBy;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Column(name = "used_at")
    private Instant usedAt;

    @Column(name = "used_document_id")
    private UUID usedDocumentId;

    @Column(name = "used_amount", precision = 18, scale = 4)
    private BigDecimal usedAmount;

    protected CreditOverride() {
    }

    public CreditOverride(Party customer, BigDecimal amount, Instant validUntil, String reason, UUID by, Instant now) {
        super(customer.getTenantId(), by, now);
        this.partyId = customer.getId();
        this.amount = amount;
        this.remaining = amount;
        this.validUntil = validUntil.truncatedTo(ChronoUnit.MICROS);
        this.reason = reason;
        this.status = ACTIVE;
        this.grantedBy = by;
        this.grantedAt = getCreatedAt();
    }

    /** Can still be used at {@code databaseNow}. */
    public boolean isLive(Instant databaseNow) {
        return ACTIVE.equals(status) && validUntil.isAfter(databaseNow);
    }

    /** ACTIVE, USED, REVOKED or EXPIRED; an ACTIVE one past its time reads EXPIRED. */
    public String statusAt(Instant databaseNow) {
        return ACTIVE.equals(status) && !isLive(databaseNow) ? EXPIRED : status;
    }

    public boolean covers(BigDecimal bill) {
        return amount.compareTo(bill) >= 0;
    }

    public void expire(UUID by, Instant now) {
        close(EXPIRED, by, now);
    }

    public void revoke(UUID by, Instant now) {
        close("REVOKED", by, now);
        this.revokedBy = by;
        this.revokedAt = getUpdatedAt();
    }

    public void use(BigDecimal bill, UUID documentId, UUID by, Instant now) {
        close("USED", by, now);
        this.usedAt = getUpdatedAt();
        this.usedDocumentId = documentId;
        this.usedAmount = bill;
    }

    private void close(String to, UUID by, Instant now) {
        if (!ACTIVE.equals(status)) {
            throw new IllegalStateException("The override is already " + status);
        }
        this.status = to;
        this.remaining = BigDecimal.ZERO;
        touched(by, now);
    }

    public UUID getPartyId() {
        return partyId;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public Instant getValidUntil() {
        return validUntil;
    }

    public String getReason() {
        return reason;
    }

    public UUID getGrantedBy() {
        return grantedBy;
    }

    public Instant getGrantedAt() {
        return grantedAt;
    }

    public UUID getRevokedBy() {
        return revokedBy;
    }

    public Instant getRevokedAt() {
        return revokedAt;
    }

    public Instant getUsedAt() {
        return usedAt;
    }

    public UUID getUsedDocumentId() {
        return usedDocumentId;
    }

    public BigDecimal getUsedAmount() {
        return usedAmount;
    }
}
