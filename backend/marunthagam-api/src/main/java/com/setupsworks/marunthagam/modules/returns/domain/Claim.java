package com.setupsworks.marunthagam.modules.returns.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MappedSuperclass;

/**
 * What a claim on a supplier and a claim from a customer have in common. The list its type comes from is a fixed
 * column the database fills in.
 */
@MappedSuperclass
public abstract class Claim extends TenantScopedEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "branch_id", nullable = false, updatable = false)
    private ReturnPlace place;

    @Column(name = "fy_id", nullable = false, updatable = false)
    private UUID fyId;

    @Column(name = "doc_no", nullable = false, updatable = false)
    private String docNo;

    @Column(name = "doc_date", nullable = false, updatable = false)
    private LocalDate docDate;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "party_id", nullable = false)
    private ReturnParty party;

    @Column(name = "claim_type", nullable = false)
    private String claimType;

    private String notes;

    @Column(name = "claimed_total", nullable = false)
    private BigDecimal claimedTotal;

    @Column(name = "credit_note_no")
    private String creditNoteNo;

    @Column(name = "credit_note_date")
    private LocalDate creditNoteDate;

    @Column(name = "credit_amount")
    private BigDecimal creditAmount;

    @Column(name = "closed_at")
    private Instant closedAt;

    @Column(name = "close_reason")
    private String closeReason;

    @Column(name = "idempotency_key", updatable = false)
    private UUID idempotencyKey;

    protected Claim() {
    }

    /** The number it was given: fixed for its whole life. */
    public record Number(ReturnPlace place, UUID fyId, String docNo, LocalDate docDate) {
    }

    /** What was typed, already checked and tidied. */
    public record Content(ReturnParty party, String claimType, String notes, List<LineContent> lines) {

        public BigDecimal total() {
            return lines.stream().map(LineContent::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        }
    }

    public record LineContent(ReturnItem item, String batchNo, LocalDate expiryDate, BigDecimal qty, BigDecimal rate,
            BigDecimal amount, String notes) {
    }

    /** The credit note that answered the claim. */
    public record CreditNote(String no, LocalDate date, BigDecimal amount) {
    }

    protected Claim(UUID tenantId, Number number, Content content, UUID idempotencyKey, UUID by, Instant now) {
        super(tenantId, by, now);
        this.place = number.place();
        this.fyId = number.fyId();
        this.docNo = number.docNo();
        this.docDate = number.docDate();
        this.idempotencyKey = idempotencyKey;
        describe(content);
    }

    protected void describe(Content content) {
        this.party = content.party();
        this.claimType = content.claimType();
        this.notes = content.notes();
        this.claimedTotal = content.total();
    }

    protected void credited(CreditNote note) {
        this.creditNoteNo = note.no();
        this.creditNoteDate = note.date();
        this.creditAmount = note.amount();
    }

    protected void closed(String reason) {
        this.closedAt = getUpdatedAt();
        this.closeReason = reason;
    }

    public ReturnPlace getPlace() {
        return place;
    }

    public UUID getFyId() {
        return fyId;
    }

    public String getDocNo() {
        return docNo;
    }

    public LocalDate getDocDate() {
        return docDate;
    }

    public ReturnParty getParty() {
        return party;
    }

    public String getClaimType() {
        return claimType;
    }

    public String getNotes() {
        return notes;
    }

    public BigDecimal getClaimedTotal() {
        return claimedTotal;
    }

    public String getCreditNoteNo() {
        return creditNoteNo;
    }

    public LocalDate getCreditNoteDate() {
        return creditNoteDate;
    }

    public BigDecimal getCreditAmount() {
        return creditAmount;
    }

    public Instant getClosedAt() {
        return closedAt;
    }

    public String getCloseReason() {
        return closeReason;
    }
}
