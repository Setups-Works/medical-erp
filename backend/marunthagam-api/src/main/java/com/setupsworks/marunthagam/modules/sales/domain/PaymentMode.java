package com.setupsworks.marunthagam.modules.sales.domain;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/**
 * A way customers pay and the pharmacy pays. The code decides the ledger its money settles to: {@code CASH} is the cash
 * ledger, everything else the default bank ledger (the same rule as V202612183100).
 */
@Entity
@Table(name = "payment_mode")
public class PaymentMode extends DocumentMaster {

    private static final String CASH = "CASH";
    private static final String BANK = "BANK_DEFAULT";

    @Column(nullable = false)
    private String code;

    @Column(name = "ledger_system_code", nullable = false)
    private String ledgerSystemCode;

    protected PaymentMode() {
    }

    public PaymentMode(UUID tenantId, UUID by, Instant now) {
        super(tenantId, by, now);
    }

    @Override
    protected void put(MasterDetails d) {
        // Only a new code picks the ledger again, so renaming a mode never moves its money.
        if (!d.code().equals(code)) {
            this.ledgerSystemCode = CASH.equals(d.code()) ? CASH : BANK;
        }
        this.code = d.code();
    }

    @Override
    public MasterDetails details() {
        return new MasterDetails(code, getName(), null, null, null, null, null, isActive(), null);
    }
}
