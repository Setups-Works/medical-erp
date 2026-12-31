package com.setupsworks.marunthagam.modules.pricing.domain;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/** The rate of a medicine on a {@link PriceList}, before GST. One per list and medicine, which the key holds. */
@Entity
@IdClass(PriceListItem.Key.class)
@Table(name = "price_list_item")
public class PriceListItem {

    public record Key(UUID priceListId, UUID itemId) implements Serializable {
    }

    @Id
    @Column(name = "price_list_id")
    private UUID priceListId;

    @Id
    @Column(name = "item_id")
    private UUID itemId;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(nullable = false, precision = 18, scale = 4)
    private BigDecimal rate;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "updated_by")
    private UUID updatedBy;

    /** Null until it is saved, so Spring Data inserts a new row instead of looking for it first. */
    @Version
    @Column(nullable = false)
    private Long version;

    protected PriceListItem() {
    }

    public PriceListItem(PriceList list, UUID itemId, BigDecimal rate, UUID by, Instant now) {
        this.priceListId = list.getId();
        this.tenantId = list.getTenantId();
        this.itemId = itemId;
        this.createdAt = now.truncatedTo(ChronoUnit.MICROS);
        this.createdBy = by;
        change(rate, by, now);
    }

    public void change(BigDecimal rate, UUID by, Instant now) {
        this.rate = rate;
        this.updatedAt = now.truncatedTo(ChronoUnit.MICROS);
        this.updatedBy = by;
    }

    public UUID getItemId() {
        return itemId;
    }

    public BigDecimal getRate() {
        return rate;
    }
}
