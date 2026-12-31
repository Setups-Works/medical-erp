package com.setupsworks.marunthagam.modules.compliance.domain;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/** How long this business keeps one kind of record, never below the legal minimum, and whether a legal hold is on. */
@Entity
@Table(name = "tenant_retention_policy")
public class TenantRetentionPolicy {

    @Embeddable
    public record Key(@Column(name = "tenant_id") UUID tenantId, @Column(name = "rule_code") String ruleCode) {
    }

    @EmbeddedId
    private Key id;

    @Column(name = "keep_years", nullable = false)
    private int keepYears;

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

    protected TenantRetentionPolicy() {
    }

    public TenantRetentionPolicy(Key id, UUID by, Instant now) {
        this.id = id;
        this.createdAt = now;
        this.createdBy = by;
    }

    public void set(int keepYears, boolean legalHold, UUID by, Instant now) {
        this.keepYears = keepYears;
        this.legalHold = legalHold;
        this.updatedAt = now;
        this.updatedBy = by;
    }
}
