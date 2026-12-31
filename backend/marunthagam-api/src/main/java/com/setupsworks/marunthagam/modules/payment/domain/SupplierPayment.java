package com.setupsworks.marunthagam.modules.payment.domain;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.AttributeOverride;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** Money paid to a supplier (ACC-02); what no bill takes is on account. */
@Entity
@Table(name = "supplier_payment")
@AttributeOverride(name = "partyId", column = @Column(name = "supplier_id", nullable = false, updatable = false))
@AttributeOverride(name = "docDate", column = @Column(name = "payment_date", nullable = false, updatable = false))
public class SupplierPayment extends SettlementDocument {

    protected SupplierPayment() {
    }

    public SupplierPayment(UUID tenantId, Facts facts, UUID by, Instant now) {
        super(tenantId, facts, by, now);
    }
}
