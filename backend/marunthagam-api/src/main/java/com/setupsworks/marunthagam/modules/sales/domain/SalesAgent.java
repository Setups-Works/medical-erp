package com.setupsworks.marunthagam.modules.sales.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** Someone outside the business who brings customers, with a commission. */
@Entity
@Table(name = "agent")
public class SalesAgent extends DocumentMaster {

    @Column(nullable = false)
    private String code;

    private String mobile;

    private String email;

    @Column(name = "commission_percent")
    private BigDecimal commissionPercent;

    private String gstin;

    private String pan;

    protected SalesAgent() {
    }

    public SalesAgent(UUID tenantId, UUID by, Instant now) {
        super(tenantId, by, now);
    }

    @Override
    protected void put(MasterDetails d) {
        this.code = d.code();
        this.mobile = d.mobile();
        this.email = d.email();
        this.commissionPercent = d.commissionPercent();
        this.gstin = d.gstin();
        this.pan = d.pan();
    }

    @Override
    public MasterDetails details() {
        return new MasterDetails(code, getName(), mobile, email, commissionPercent, gstin, null, isActive(), pan);
    }
}
