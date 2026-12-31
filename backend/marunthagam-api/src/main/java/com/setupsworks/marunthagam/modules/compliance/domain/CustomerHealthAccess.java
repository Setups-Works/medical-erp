package com.setupsworks.marunthagam.modules.compliance.domain;

import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;

import org.springframework.data.domain.Persistable;

/** Who read a customer's health notes, when and for what purpose. Written once per reading, and kept after an erasure. */
@Entity
@Table(name = "customer_health_access")
public class CustomerHealthAccess implements Persistable<UUID> {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "party_id", nullable = false, updatable = false)
    private UUID partyId;

    @Column(name = "actor_id", nullable = false, updatable = false)
    private UUID actorId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private PrescriptionAccessPurpose purpose;

    @Column(name = "accessed_at", nullable = false, updatable = false)
    private Instant accessedAt;

    @Transient
    private boolean fresh;

    protected CustomerHealthAccess() {
    }

    public CustomerHealthAccess(UUID tenantId, UUID partyId, UUID actorId, PrescriptionAccessPurpose purpose, Instant now) {
        this.id = Uuids.v7();
        this.tenantId = tenantId;
        this.partyId = partyId;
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
