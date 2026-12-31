package com.setupsworks.marunthagam.modules.payment.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** A customer's cheque that came back unpaid (ACC-14). Written once, never changed (a database trigger too). */
@Entity
@Table(name = "cheque_bounce")
public class ChequeBounce extends TenantScopedEntity {

    @Column(name = "branch_id", nullable = false, updatable = false)
    private UUID branchId;

    @Column(name = "receipt_id", nullable = false, updatable = false)
    private UUID receiptId;

    @Column(name = "customer_id", nullable = false, updatable = false)
    private UUID customerId;

    @Column(name = "bounced_on", nullable = false, updatable = false)
    private LocalDate bouncedOn;

    @Column(name = "reason_code", nullable = false, updatable = false)
    private String reasonCode;

    @Column(updatable = false)
    private String note;

    /** The bank charge billed to the customer; 0 when none. */
    @Column(nullable = false, updatable = false)
    private BigDecimal charge;

    protected ChequeBounce() {
    }

    public ChequeBounce(CustomerReceipt receipt, LocalDate bouncedOn, String reasonCode, String note, BigDecimal charge,
            UUID by, Instant now) {
        super(receipt.getTenantId(), by, now);
        this.branchId = receipt.getBranchId();
        this.receiptId = receipt.getId();
        this.customerId = receipt.getPartyId();
        this.bouncedOn = bouncedOn;
        this.reasonCode = reasonCode;
        this.note = note;
        this.charge = charge;
    }

    public boolean isChargeBilled() {
        return charge.signum() > 0;
    }

    public UUID getBranchId() {
        return branchId;
    }

    public UUID getReceiptId() {
        return receiptId;
    }

    public UUID getCustomerId() {
        return customerId;
    }

    public LocalDate getBouncedOn() {
        return bouncedOn;
    }

    public String getReasonCode() {
        return reasonCode;
    }

    public String getNote() {
        return note;
    }

    public BigDecimal getCharge() {
        return charge;
    }
}
