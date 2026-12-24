package com.setupsworks.marunthagam.modules.sync.domain;

import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/** A computer or counter registered to one branch (AUT-11). Retired, never deleted: offline documents may carry its id. */
@Entity
@Table(name = "device")
public class Device {

    public enum Status { ACTIVE, RETIRED }

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "branch_id", nullable = false, updatable = false)
    private UUID branchId;

    @Column(nullable = false)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    @Column(name = "counter_id")
    private UUID counterId;

    @Column(name = "registered_by", updatable = false)
    private UUID registeredBy;

    @Column(name = "last_sync_at")
    private Instant lastSyncAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "updated_by")
    private UUID updatedBy;

    @jakarta.persistence.Column(name = "public_key")
    private String publicKey;

    @jakarta.persistence.Column(name = "key_registered_at")
    private Instant keyRegisteredAt;

    public String getPublicKey() {
        return publicKey;
    }

    public void registerKey(String key, Instant now) {
        this.publicKey = key;
        this.keyRegisteredAt = now;
    }

    public void synced(Instant now) {
        this.lastSyncAt = now;
    }

    @Version
    private long version;

    protected Device() {
    }

    public Device(UUID tenantId, UUID branchId, String name, UUID by, Instant now) {
        this.id = Uuids.v7();
        this.tenantId = tenantId;
        this.branchId = branchId;
        this.name = name;
        this.status = Status.ACTIVE;
        this.registeredBy = by;
        this.createdAt = now;
        this.createdBy = by;
        this.updatedAt = now;
        this.updatedBy = by;
    }

    public void change(String newName, Status newStatus, UUID by, Instant now) {
        this.name = newName;
        this.status = newStatus;
        if (newStatus == Status.RETIRED) {
            this.counterId = null; // a retired device holds no counter; bringing it back needs a new assignment
        }
        this.updatedAt = now;
        this.updatedBy = by;
    }

    public void assignCounter(UUID newCounterId, UUID by, Instant now) {
        this.counterId = newCounterId;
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

    public UUID getCounterId() {
        return counterId;
    }

    public Status getStatus() {
        return status;
    }

    public Instant getLastSyncAt() {
        return lastSyncAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public long getVersion() {
        return version;
    }
}
