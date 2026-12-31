package com.setupsworks.marunthagam.modules.compliance.domain;

import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** A registered pharmacist the pharmacy authorises (CMP-04). Never deleted, only made inactive. */
@Entity
@Table(name = "pharmacist")
public class Pharmacist extends TenantScopedEntity {

    @Embedded
    private PharmacistDetails details;

    protected Pharmacist() {
    }

    public Pharmacist(UUID tenantId, PharmacistDetails details, UUID by, Instant now) {
        super(tenantId, by, now);
        this.details = details;
    }

    /** The whole set of values. Call it only when something differs: it always raises the version. */
    public void change(PharmacistDetails details, UUID by, Instant now) {
        this.details = details;
        touched(by, now);
    }

    public PharmacistDetails getDetails() {
        return details;
    }
}
