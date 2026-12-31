package com.setupsworks.marunthagam.modules.payment.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.AttributeOverride;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** What a supplier payment settles of one purchase invoice. */
@Entity
@Table(name = "supplier_payment_allocation")
@AttributeOverride(name = "documentId", column = @Column(name = "payment_id", nullable = false, updatable = false))
public class SupplierPaymentAllocation extends SettlementAllocation {

    /** The only kind of bill there is so far. */
    @Column(name = "doc_type", nullable = false, updatable = false)
    private String billType;

    protected SupplierPaymentAllocation() {
    }

    public SupplierPaymentAllocation(SupplierPayment payment, UUID invoiceId, BigDecimal amount, UUID by, Instant now) {
        super(payment, invoiceId, amount, by, now);
        this.billType = "PURCHASE_INVOICE";
    }
}
