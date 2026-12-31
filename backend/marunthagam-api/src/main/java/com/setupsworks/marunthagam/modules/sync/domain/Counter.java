package com.setupsworks.marunthagam.modules.sync.domain;

import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/** A billing point of a branch with an optional default printer profile (DSK-03). Made inactive, never deleted. */
@Entity
@Table(name = "counter")
public class Counter {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "branch_id", nullable = false, updatable = false)
    private UUID branchId;

    @Column(nullable = false)
    private String name;

    @Column(name = "printer_profile_id")
    private UUID printerProfileId;

    @Column(name = "has_cash_drawer", nullable = false)
    private boolean hasCashDrawer;

    @Column(name = "visible_line_columns", nullable = false)
    private int visibleLineColumns;

    @Column(nullable = false)
    private boolean active;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "updated_by")
    private UUID updatedBy;

    @Version
    private long version;

    protected Counter() {
    }

    public Counter(UUID tenantId, UUID branchId, String name, UUID printerProfileId, boolean hasCashDrawer,
            int visibleLineColumns, UUID by, Instant now) {
        this.id = Uuids.v7();
        this.tenantId = tenantId;
        this.branchId = branchId;
        this.name = name;
        this.printerProfileId = printerProfileId;
        this.hasCashDrawer = hasCashDrawer;
        this.visibleLineColumns = visibleLineColumns;
        this.active = true;
        this.createdAt = now;
        this.createdBy = by;
        this.updatedAt = now;
        this.updatedBy = by;
    }

    public void change(String newName, UUID newPrinterProfileId, boolean newHasCashDrawer, int newVisibleLineColumns,
            boolean newActive, UUID by, Instant now) {
        this.name = newName;
        this.printerProfileId = newPrinterProfileId;
        this.hasCashDrawer = newHasCashDrawer;
        this.visibleLineColumns = newVisibleLineColumns;
        this.active = newActive;
        this.updatedAt = now;
        this.updatedBy = by;
    }

    public UUID getId() {
        return id;
    }

    public UUID getBranchId() {
        return branchId;
    }

    public String getName() {
        return name;
    }

    public UUID getPrinterProfileId() {
        return printerProfileId;
    }

    public boolean isHasCashDrawer() {
        return hasCashDrawer;
    }

    public int getVisibleLineColumns() {
        return visibleLineColumns;
    }

    public boolean isActive() {
        return active;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public long getVersion() {
        return version;
    }
}
