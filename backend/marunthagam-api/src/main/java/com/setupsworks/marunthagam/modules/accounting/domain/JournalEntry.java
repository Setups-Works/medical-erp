package com.setupsworks.marunthagam.modules.accounting.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** A journal, contra, receipt or payment voucher a person typed (ACX-01). It is never edited, only reversed. */
@Entity
@Table(name = "journal_entry")
public class JournalEntry extends TenantScopedEntity {

    private static final String POSTED = "POSTED";

    @Column(name = "branch_id", nullable = false, updatable = false)
    private UUID branchId;

    @Column(name = "fy_id", nullable = false, updatable = false)
    private UUID yearId;

    @Column(name = "kind", nullable = false, updatable = false)
    private String kind;

    @Column(name = "doc_no", nullable = false, updatable = false)
    private String docNo;

    @Column(name = "voucher_date", nullable = false, updatable = false)
    private LocalDate date;

    @Column(name = "narration", nullable = false, updatable = false)
    private String narration;

    @Column(name = "reference", updatable = false)
    private String reference;

    @Column(name = "amount", nullable = false, updatable = false)
    private BigDecimal amount;

    @Column(name = "lines", nullable = false, updatable = false)
    private int lines;

    @Column(name = "payload_hash", nullable = false, updatable = false)
    private String payloadHash;

    @Column(name = "status", nullable = false)
    private String status = POSTED;

    @Column(name = "reversed_at")
    private Instant reversedAt;

    @Column(name = "reversed_by")
    private UUID reversedBy;

    @Column(name = "reverse_reason")
    private String reverseReason;

    protected JournalEntry() {
    }

    public JournalEntry(UUID id, UUID tenantId, UUID branchId, UUID yearId, String kind, String docNo, LocalDate date,
            String narration, String reference, BigDecimal amount, int lines, String payloadHash, UUID by,
            Instant now) {
        super(id, tenantId, by, now);
        this.branchId = branchId;
        this.yearId = yearId;
        this.kind = kind;
        this.docNo = docNo;
        this.date = date;
        this.narration = narration;
        this.reference = reference;
        this.amount = amount;
        this.lines = lines;
        this.payloadHash = payloadHash;
    }

    public void reverse(String reason, UUID by, Instant now) {
        status = "REVERSED";
        reversedAt = now;
        reversedBy = by;
        reverseReason = reason;
        touched(by, now);
    }

    public boolean isPosted() {
        return POSTED.equals(status);
    }

    public UUID getBranchId() {
        return branchId;
    }

    public UUID getYearId() {
        return yearId;
    }

    public String getKind() {
        return kind;
    }

    public String getDocNo() {
        return docNo;
    }

    public LocalDate getDate() {
        return date;
    }

    public String getNarration() {
        return narration;
    }

    public String getReference() {
        return reference;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public int getLines() {
        return lines;
    }

    public String getPayloadHash() {
        return payloadHash;
    }

    public String getStatus() {
        return status;
    }

    public Instant getReversedAt() {
        return reversedAt;
    }

    public UUID getReversedBy() {
        return reversedBy;
    }

    public String getReverseReason() {
        return reverseReason;
    }
}
