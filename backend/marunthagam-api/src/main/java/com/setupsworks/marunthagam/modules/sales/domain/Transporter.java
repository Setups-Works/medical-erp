package com.setupsworks.marunthagam.modules.sales.domain;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** Who carries wholesale goods. */
@Entity
@Table(name = "transporter")
public class Transporter extends DocumentMaster {

    private String gstin;

    private String mobile;

    protected Transporter() {
    }

    public Transporter(UUID tenantId, UUID by, Instant now) {
        super(tenantId, by, now);
    }

    @Override
    protected void put(MasterDetails d) {
        this.gstin = d.gstin();
        this.mobile = d.mobile();
    }

    @Override
    public MasterDetails details() {
        return new MasterDetails(null, getName(), mobile, null, null, gstin, null, isActive(), null);
    }
}
