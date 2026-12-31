package com.setupsworks.marunthagam.modules.sync.domain;

import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/** How a branch prints a bill: paper, copies, auto cut (DSK-03). Made inactive, never deleted. */
@Entity
@Table(name = "printer_profile")
public class PrinterProfile {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "branch_id", nullable = false, updatable = false)
    private UUID branchId;

    @Column(nullable = false)
    private String name;

    @Column(name = "paper_size", nullable = false)
    private String paperSize;

    @Column(nullable = false)
    private short copies;

    @Column(name = "auto_cut", nullable = false)
    private boolean autoCut;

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

    protected PrinterProfile() {
    }

    public PrinterProfile(UUID tenantId, UUID branchId, String name, String paperSize, int copies, boolean autoCut,
            UUID by, Instant now) {
        this.id = Uuids.v7();
        this.tenantId = tenantId;
        this.branchId = branchId;
        this.name = name;
        this.paperSize = paperSize;
        this.copies = (short) copies;
        this.autoCut = autoCut;
        this.active = true;
        this.createdAt = now;
        this.createdBy = by;
        this.updatedAt = now;
        this.updatedBy = by;
    }

    public void change(String newName, String newPaperSize, int newCopies, boolean newAutoCut, boolean newActive,
            UUID by, Instant now) {
        this.name = newName;
        this.paperSize = newPaperSize;
        this.copies = (short) newCopies;
        this.autoCut = newAutoCut;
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

    public String getPaperSize() {
        return paperSize;
    }

    public int getCopies() {
        return copies;
    }

    public boolean isAutoCut() {
        return autoCut;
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
