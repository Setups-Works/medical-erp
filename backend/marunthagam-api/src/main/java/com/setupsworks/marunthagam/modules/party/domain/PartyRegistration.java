package com.setupsworks.marunthagam.modules.party.domain;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/**
 * A link a retailer or customer registers through, and what they submitted (PTY-33). SENT, then PENDING once submitted,
 * then APPROVED or REJECTED; REVOKED from either of the first two. Only the link token's SHA-256 is kept.
 */
@Entity
@Table(name = "party_registration")
public class PartyRegistration extends TenantScopedEntity {

    public static final String SENT = "SENT";
    public static final String PENDING = "PENDING";
    public static final String EXPIRED = "EXPIRED";

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "token_hash", nullable = false, updatable = false, length = 64)
    private String tokenHash;

    @Column(name = "recipient_name", nullable = false, updatable = false)
    private String recipientName;

    @Column(name = "recipient_email", updatable = false)
    private String recipientEmail;

    @Column(updatable = false)
    private String kind;

    @Column(updatable = false)
    private String note;

    @Column(nullable = false)
    private String status;

    @Column(name = "expires_at", nullable = false, updatable = false)
    private Instant expiresAt;

    /** The submitted form as JSON; null until it is submitted. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private String payload;

    @Column(name = "submitted_name")
    private String submittedName;

    @Column(name = "submitted_gstin")
    private String submittedGstin;

    @Column(name = "submitted_at")
    private Instant submittedAt;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @Column(name = "reviewed_by")
    private UUID reviewedBy;

    @Column(name = "reject_reason")
    private String rejectReason;

    @Column(name = "party_id")
    private UUID partyId;

    protected PartyRegistration() {
    }

    public PartyRegistration(UUID tenantId, String tokenHash, Recipient recipient, Instant expiresAt, UUID by,
            Instant now) {
        super(tenantId, by, now);
        this.tokenHash = tokenHash;
        this.recipientName = recipient.name();
        this.recipientEmail = recipient.email();
        this.kind = recipient.kind();
        this.note = recipient.note();
        this.status = SENT;
        this.expiresAt = expiresAt.truncatedTo(ChronoUnit.MICROS);
    }

    /** Who the link is for. {@code kind}: a customer type that is fixed on the form, or null. */
    public record Recipient(String name, String email, String kind, String note) {
    }

    /** Waiting for the party and not past its time. */
    public boolean isOpen(Instant now) {
        return SENT.equals(status) && expiresAt.isAfter(now);
    }

    /** The stored status; a link nobody used in time reads EXPIRED. */
    public String statusAt(Instant now) {
        return SENT.equals(status) && !isOpen(now) ? EXPIRED : status;
    }

    public boolean isPending() {
        return PENDING.equals(status);
    }

    /** By the party itself, who has no account: the row keeps showing the person who made the link. */
    public void submit(String payload, String name, String gstin, Instant now) {
        this.status = PENDING;
        this.payload = payload;
        this.submittedName = name;
        this.submittedGstin = gstin;
        touched(getCreatedBy(), now);
        this.submittedAt = getUpdatedAt();
    }

    public void revoke(UUID by, Instant now) {
        this.status = "REVOKED";
        touched(by, now);
    }

    public void approve(UUID partyId, UUID by, Instant now) {
        review("APPROVED", by, now);
        this.partyId = partyId;
    }

    public void reject(String reason, UUID by, Instant now) {
        review("REJECTED", by, now);
        this.rejectReason = reason;
    }

    private void review(String to, UUID by, Instant now) {
        this.status = to;
        touched(by, now);
        this.reviewedBy = by;
        this.reviewedAt = getUpdatedAt();
    }

    public String getRecipientName() {
        return recipientName;
    }

    public String getRecipientEmail() {
        return recipientEmail;
    }

    public String getKind() {
        return kind;
    }

    public String getNote() {
        return note;
    }

    public String getStatus() {
        return status;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public String getPayload() {
        return payload;
    }

    public String getSubmittedName() {
        return submittedName;
    }

    public String getSubmittedGstin() {
        return submittedGstin;
    }

    public Instant getSubmittedAt() {
        return submittedAt;
    }

    public Instant getReviewedAt() {
        return reviewedAt;
    }

    public String getRejectReason() {
        return rejectReason;
    }

    public UUID getPartyId() {
        return partyId;
    }
}
