package com.setupsworks.marunthagam.modules.sales.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** A salesman, with the percent of commission they get. */
@Entity
@Table(name = "salesman")
public class Salesman extends DocumentMaster {

    @Column(nullable = false)
    private String code;

    private String mobile;

    private String email;

    @Column(name = "commission_percent")
    private BigDecimal commissionPercent;

    protected Salesman() {
    }

    public Salesman(UUID tenantId, UUID by, Instant now) {
        super(tenantId, by, now);
    }

    @Override
    protected void put(MasterDetails d) {
        this.code = d.code();
        this.mobile = d.mobile();
        this.email = d.email();
        this.commissionPercent = d.commissionPercent();
    }

    @Override
    public MasterDetails details() {
        return new MasterDetails(code, getName(), mobile, email, commissionPercent, null, null, isActive(), null);
    }
}
