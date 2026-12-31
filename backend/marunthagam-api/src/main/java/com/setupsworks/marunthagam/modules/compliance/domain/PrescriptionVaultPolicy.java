package com.setupsworks.marunthagam.modules.compliance.domain;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/** Whether this business holds every prescription record back from deletion. No row means no hold. */
@Entity
@Table(name = "tenant_prescription_vault_policy")
public class PrescriptionVaultPolicy {

    @Id
    @Column(name = "tenant_id")
    private UUID tenantId;

    @Column(name = "legal_hold", nullable = false)
    private boolean legalHold;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "updated_by")
    private UUID updatedBy;

    @Version
    @Column(nullable = false)
    private Long version;

    protected PrescriptionVaultPolicy() {
    }

    public PrescriptionVaultPolicy(UUID tenantId, UUID by, Instant now) {
        this.tenantId = tenantId;
        this.createdAt = now;
        this.createdBy = by;
    }

    public void hold(boolean on, UUID by, Instant now) {
        this.legalHold = on;
        this.updatedAt = now;
        this.updatedBy = by;
    }

    public boolean isLegalHold() {
        return legalHold;
    }
}
