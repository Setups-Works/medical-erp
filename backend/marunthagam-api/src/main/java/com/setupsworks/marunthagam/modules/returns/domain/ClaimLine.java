package com.setupsworks.marunthagam.modules.returns.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MappedSuperclass;

/** One medicine of a claim. A changed claim gets new lines; a line itself never changes. */
@MappedSuperclass
public abstract class ClaimLine extends TenantScopedEntity {

    @Column(name = "line_no", nullable = false, updatable = false)
    private int lineNo;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "item_id", nullable = false, updatable = false)
    private ReturnItem item;

    @Column(name = "batch_no", updatable = false)
    private String batchNo;

    @Column(name = "expiry_date", updatable = false)
    private LocalDate expiryDate;

    @Column(nullable = false, updatable = false)
    private BigDecimal qty;

    @Column(nullable = false, updatable = false)
    private BigDecimal rate;

    @Column(nullable = false, updatable = false)
    private BigDecimal amount;

    @Column(updatable = false)
    private String notes;

    protected ClaimLine() {
    }

    protected ClaimLine(UUID tenantId, int lineNo, Claim.LineContent content, UUID by, Instant now) {
        super(tenantId, by, now);
        this.lineNo = lineNo;
        this.item = content.item();
        this.batchNo = content.batchNo();
        this.expiryDate = content.expiryDate();
        this.qty = content.qty();
        this.rate = content.rate();
        this.amount = content.amount();
        this.notes = content.notes();
    }

    public int getLineNo() {
        return lineNo;
    }

    public ReturnItem getItem() {
        return item;
    }

    public String getBatchNo() {
        return batchNo;
    }

    public LocalDate getExpiryDate() {
        return expiryDate;
    }

    public BigDecimal getQty() {
        return qty;
    }

    public BigDecimal getRate() {
        return rate;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public String getNotes() {
        return notes;
    }
}
