package com.setupsworks.marunthagam.modules.catalog.domain;

import java.io.Serializable;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;

import org.springframework.data.domain.Persistable;

/** The rack a medicine is kept on at one branch (CAT-07): one per medicine and branch, which the key holds. */
@Entity
@IdClass(ItemRack.Key.class)
@Table(name = "item_rack")
public class ItemRack implements Persistable<ItemRack.Key> {

    public record Key(UUID tenantId, UUID branchId, UUID itemId) implements Serializable {
    }

    @Id
    @Column(name = "tenant_id")
    private UUID tenantId;

    @Id
    @Column(name = "branch_id")
    private UUID branchId;

    @Id
    @Column(name = "item_id")
    private UUID itemId;

    @Column(name = "rack_id", nullable = false)
    private UUID rackId;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "updated_by")
    private UUID updatedBy;

    /** The key is always set, so this tells Spring Data to insert instead of looking for the row first. */
    @Transient
    private boolean fresh;

    protected ItemRack() {
    }

    public ItemRack(Rack rack, UUID itemId, UUID by, Instant now) {
        this.tenantId = rack.getTenantId();
        this.branchId = rack.getBranchId();
        this.itemId = itemId;
        this.fresh = true;
        put(rack, by, now);
    }

    /** To another rack of the same branch. */
    public void moveTo(Rack rack, UUID by, Instant now) {
        if (!rack.getBranchId().equals(branchId)) {
            throw new IllegalArgumentException("A medicine moves between racks of one branch only");
        }
        put(rack, by, now);
    }

    private void put(Rack rack, UUID by, Instant now) {
        this.rackId = rack.getId();
        this.updatedAt = now.truncatedTo(ChronoUnit.MICROS);
        this.updatedBy = by;
    }

    @Override
    public Key getId() {
        return new Key(tenantId, branchId, itemId);
    }

    @Override
    public boolean isNew() {
        return fresh;
    }

    public UUID getItemId() {
        return itemId;
    }

    public UUID getRackId() {
        return rackId;
    }
}
