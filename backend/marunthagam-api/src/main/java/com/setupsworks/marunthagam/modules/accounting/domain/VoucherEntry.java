package com.setupsworks.marunthagam.modules.accounting.domain;

import java.math.BigDecimal;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** One debit or credit of a voucher. Saved with its voucher, never changed. */
@Entity
@Table(name = "voucher_entry")
public class VoucherEntry {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "voucher_id", nullable = false, updatable = false)
    private Voucher voucher;

    @Column(name = "line_no", nullable = false, updatable = false)
    private int lineNo;

    @Column(name = "ledger_id", nullable = false, updatable = false)
    private UUID ledgerId;

    /** DR or CR; the amount is always above zero. */
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(nullable = false, updatable = false, length = 2)
    private String side;

    @Column(nullable = false, updatable = false, precision = 18, scale = 4)
    private BigDecimal amount;

    protected VoucherEntry() {
    }

    VoucherEntry(Voucher voucher, int lineNo, UUID ledgerId, String side, BigDecimal amount) {
        this.id = Uuids.v7();
        this.tenantId = voucher.getTenantId();
        this.voucher = voucher;
        this.lineNo = lineNo;
        this.ledgerId = ledgerId;
        this.side = side;
        this.amount = amount;
    }

    public UUID getId() {
        return id;
    }

    public int getLineNo() {
        return lineNo;
    }

    public UUID getLedgerId() {
        return ledgerId;
    }

    public String getSide() {
        return side;
    }

    public BigDecimal getAmount() {
        return amount;
    }
}
