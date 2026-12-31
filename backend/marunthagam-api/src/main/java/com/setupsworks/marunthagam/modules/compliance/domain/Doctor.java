package com.setupsworks.marunthagam.modules.compliance.domain;

import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** A prescribing doctor the pharmacy records (PTY-05, PTY-32). Never deleted, only made inactive. */
@Entity
@Table(name = "doctor")
public class Doctor extends TenantScopedEntity {

    @Embedded
    private DoctorDetails details;

    protected Doctor() {
    }

    public Doctor(UUID tenantId, DoctorDetails details, UUID by, Instant now) {
        super(tenantId, by, now);
        this.details = details;
    }

    /** The whole set of values. Call it only when something differs: it always raises the version. */
    public void change(DoctorDetails details, UUID by, Instant now) {
        this.details = details;
        touched(by, now);
    }

    public DoctorDetails getDetails() {
        return details;
    }
}
