package com.setupsworks.marunthagam.modules.inventory.domain;

import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** A group a pharmacy makes for its batches, such as "cold chain" (IJX-03). The code is stored upper-case and never changes. */
@Entity
@Table(name = "batch_category")
public class BatchCategory extends TenantScopedEntity {

    @Column(name = "code", nullable = false, updatable = false)
    private String code;

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "description")
    private String description;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    @Column(name = "idempotency_key", updatable = false)
    private UUID idempotencyKey;

    protected BatchCategory() {
    }

    public BatchCategory(UUID tenantId, String code, String name, String description, UUID idempotencyKey, UUID by,
            Instant now) {
        super(tenantId, by, now);
        this.code = code;
        this.name = name;
        this.description = description;
        this.idempotencyKey = idempotencyKey;
    }

    public void change(String name, String description, boolean active, UUID by, Instant now) {
        this.name = name;
        this.description = description;
        this.active = active;
        touched(by, now);
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public boolean isActive() {
        return active;
    }

    public UUID getIdempotencyKey() {
        return idempotencyKey;
    }
}
