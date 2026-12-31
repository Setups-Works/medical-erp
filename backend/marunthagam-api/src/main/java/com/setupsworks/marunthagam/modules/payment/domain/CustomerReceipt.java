package com.setupsworks.marunthagam.modules.payment.domain;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.AttributeOverride;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** Money received from a customer (ACC-01); what no invoice takes is on account. */
@Entity
@Table(name = "customer_receipt")
@AttributeOverride(name = "partyId", column = @Column(name = "customer_id", nullable = false, updatable = false))
@AttributeOverride(name = "docDate", column = @Column(name = "receipt_date", nullable = false, updatable = false))
public class CustomerReceipt extends SettlementDocument {

    protected CustomerReceipt() {
    }

    public CustomerReceipt(UUID tenantId, Facts facts, UUID by, Instant now) {
        super(tenantId, facts, by, now);
    }
}
