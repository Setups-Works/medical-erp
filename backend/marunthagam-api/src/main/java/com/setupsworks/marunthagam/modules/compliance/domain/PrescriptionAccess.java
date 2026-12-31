package com.setupsworks.marunthagam.modules.compliance.domain;

import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;

import org.springframework.data.domain.Persistable;

/** Who opened a prescription, when and for what purpose. Written once per opening, never changed. */
@Entity
@Table(name = "prescription_access_event")
public class PrescriptionAccess implements Persistable<UUID> {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "prescription_id", nullable = false, updatable = false)
    private UUID prescriptionId;

    @Column(name = "actor_id", nullable = false, updatable = false)
    private UUID actorId;

    /** A {@link PrescriptionAccessPurpose}. */
    @Column(nullable = false, updatable = false)
    private String purpose;

    @Column(name = "accessed_at", nullable = false, updatable = false)
    private Instant accessedAt;

    @Transient
    private boolean fresh;

    protected PrescriptionAccess() {
    }

    public PrescriptionAccess(UUID tenantId, UUID prescriptionId, UUID actorId, String purpose, Instant now) {
        this.id = Uuids.v7();
        this.tenantId = tenantId;
        this.prescriptionId = prescriptionId;
        this.actorId = actorId;
        this.purpose = purpose;
        this.accessedAt = now;
        this.fresh = true;
    }

    @Override
    public UUID getId() {
        return id;
    }

    /** The key is always set, so Spring Data would otherwise look for the row before inserting it. */
    @Override
    public boolean isNew() {
        return fresh;
    }
}
