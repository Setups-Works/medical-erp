package com.setupsworks.marunthagam.modules.sales.domain;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** A way customers pay. The ledger it posts to is kept by accounting. */
@Entity
@Table(name = "payment_mode")
public class PaymentMode extends DocumentMaster {

    @Column(nullable = false)
    private String code;

    protected PaymentMode() {
    }

    public PaymentMode(UUID tenantId, UUID by, Instant now) {
        super(tenantId, by, now);
    }

    @Override
    protected void put(MasterDetails d) {
        this.code = d.code();
    }

    @Override
    public MasterDetails details() {
        return new MasterDetails(code, getName(), null, null, null, null, null, isActive(), null);
    }
}
