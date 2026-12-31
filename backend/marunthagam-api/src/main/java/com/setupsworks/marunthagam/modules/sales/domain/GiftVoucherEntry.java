package com.setupsworks.marunthagam.modules.sales.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** One movement of a gift voucher's balance. Never changed. */
@Entity
@Table(name = "gift_voucher_entry")
public class GiftVoucherEntry {

    /** RETURN: the value of an exchanged return; EXPIRE: what was left became income. */
    public enum Kind {
        SALE, RETURN, REDEEM, REFUND, EXPIRE
    }

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "branch_id", nullable = false, updatable = false)
    private UUID branchId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "voucher_id", nullable = false, updatable = false)
    private GiftVoucher voucher;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private Kind kind;

    @Column(nullable = false, updatable = false)
    private BigDecimal amount;

    @Column(name = "balance_after", nullable = false, updatable = false)
    private BigDecimal balanceAfter;

    @Column(name = "entry_date", nullable = false, updatable = false)
    private LocalDate on;

    @Column(updatable = false)
    private String tender;

    @Column(updatable = false)
    private String reference;

    @Column(name = "invoice_id", updatable = false)
    private UUID invoiceId;

    @Column(updatable = false)
    private String note;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    protected GiftVoucherEntry() {
    }

    GiftVoucherEntry(GiftVoucher voucher, GiftVoucher.Movement m, UUID by, Instant now) {
        this.id = Uuids.v7();
        this.tenantId = voucher.getTenantId();
        this.voucher = voucher;
        this.branchId = m.branchId();
        this.kind = m.kind();
        this.amount = m.amount();
        this.balanceAfter = m.after();
        this.on = m.on();
        this.tender = m.tender();
        this.reference = m.reference();
        this.invoiceId = m.invoiceId();
        this.note = m.note();
        this.createdAt = now;
        this.createdBy = by;
    }

    public UUID getId() {
        return id;
    }
}
