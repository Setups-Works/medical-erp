package com.setupsworks.marunthagam.modules.catalog.domain;

import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/**
 * A rack, shelf or bin of one branch (CAT-07). The code is stored upper-case. It never moves to another branch and is
 * never deleted, only made inactive.
 */
@Entity
@Table(name = "rack")
public class Rack extends TenantScopedEntity {

    @Column(name = "branch_id", nullable = false, updatable = false)
    private UUID branchId;

    @Column(nullable = false)
    private String code;

    @Column(nullable = false)
    private String name;

    @Column(name = "shelf_note")
    private String note;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    protected Rack() {
    }

    /** The code is already upper-case and the text tidied; no note is null, not blank. */
    public Rack(UUID tenantId, UUID branchId, String code, String name, String note, boolean active, UUID by,
            Instant now) {
        super(tenantId, by, now);
        this.branchId = branchId;
        this.code = code;
        this.name = name;
        this.note = note;
        this.active = active;
    }

    /** The whole set of values. Call it only when something differs: it always raises the version. */
    public void change(String code, String name, String note, boolean active, UUID by, Instant now) {
        this.code = code;
        this.name = name;
        this.note = note;
        this.active = active;
        touched(by, now);
    }

    /** The same rack in another branch, without the medicines on it. */
    public Rack copyTo(UUID otherBranchId, UUID by, Instant now) {
        return new Rack(getTenantId(), otherBranchId, code, name, note, active, by, now);
    }

    public UUID getBranchId() {
        return branchId;
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public String getNote() {
        return note;
    }

    public boolean isActive() {
        return active;
    }
}
