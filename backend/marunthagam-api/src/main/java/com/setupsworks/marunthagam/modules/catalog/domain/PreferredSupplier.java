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
import jakarta.persistence.Version;

/** One of the ranked suppliers to buy a medicine from (CAT-27); rank 1 first. The supplier is the party module's. */
@Entity
@IdClass(PreferredSupplier.Key.class)
@Table(name = "item_preferred_supplier")
public class PreferredSupplier {

    public record Key(UUID tenantId, UUID itemId, int place) implements Serializable {
    }

    @Id
    @Column(name = "tenant_id")
    private UUID tenantId;

    @Id
    @Column(name = "item_id")
    private UUID itemId;

    /** The rank. Not called that here: {@code rank} is a function in JPQL. */
    @Id
    @Column(name = "rank")
    private int place;

    @Column(name = "party_id", nullable = false)
    private UUID supplierId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "updated_by")
    private UUID updatedBy;

    /** Null until saved, which is how Spring Data knows a new row. */
    @Version
    @Column(nullable = false)
    private Long version;

    protected PreferredSupplier() {
    }

    public PreferredSupplier(Item item, int place, UUID supplierId, UUID by, Instant now) {
        this.tenantId = item.getTenantId();
        this.itemId = item.getId();
        this.place = place;
        this.supplierId = supplierId;
        this.createdAt = now.truncatedTo(ChronoUnit.MICROS);
        this.createdBy = by;
        this.updatedAt = createdAt;
        this.updatedBy = by;
    }

    public UUID getSupplierId() {
        return supplierId;
    }
}
