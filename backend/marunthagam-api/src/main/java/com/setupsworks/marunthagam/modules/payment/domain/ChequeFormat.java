package com.setupsworks.marunthagam.modules.payment.domain;

import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** A business's own print layout of a cheque leaf (ACC-16). */
@Entity
@Table(name = "cheque_format")
public class ChequeFormat extends TenantScopedEntity {

    @Column(nullable = false)
    private String name;

    @Embedded
    private ChequeLayout layout;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    protected ChequeFormat() {
    }

    public ChequeFormat(UUID tenantId, String name, ChequeLayout layout, UUID by, Instant now) {
        super(tenantId, by, now);
        this.name = name;
        this.layout = layout;
        this.active = true;
    }

    public void change(String name, ChequeLayout layout, boolean active, UUID by, Instant now) {
        this.name = name;
        this.layout = layout;
        this.active = active;
        touched(by, now);
    }

    public String getName() {
        return name;
    }

    public ChequeLayout getLayout() {
        return layout;
    }

    public boolean isActive() {
        return active;
    }
}
