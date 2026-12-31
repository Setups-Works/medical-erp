package com.setupsworks.marunthagam.modules.accounting.domain;

import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** A narration kept to be used again; a null kind fits every voucher. */
@Entity
@Table(name = "narration_template")
public class NarrationTemplate extends TenantScopedEntity {

    @Column(name = "kind")
    private String kind;

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "text", nullable = false)
    private String text;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    protected NarrationTemplate() {
    }

    public NarrationTemplate(UUID tenantId, String kind, String name, String text, UUID by, Instant now) {
        super(tenantId, by, now);
        this.kind = kind;
        this.name = name;
        this.text = text;
    }

    public void change(String kind, String name, String text, boolean active, UUID by, Instant now) {
        this.kind = kind;
        this.name = name;
        this.text = text;
        this.active = active;
        touched(by, now);
    }

    public String getKind() {
        return kind;
    }

    public String getName() {
        return name;
    }

    public String getText() {
        return text;
    }

    public boolean isActive() {
        return active;
    }
}
