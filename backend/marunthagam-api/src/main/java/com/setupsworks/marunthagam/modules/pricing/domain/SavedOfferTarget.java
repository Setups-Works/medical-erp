package com.setupsworks.marunthagam.modules.pricing.domain;

import java.math.BigDecimal;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;

import org.springframework.data.domain.Persistable;

/**
 * One thing a {@link SavedOffer} is for: a medicine, a category or a manufacturer. An offer's targets are replaced as a whole;
 * only a medicine merge changes one.
 */
@Entity
@Table(name = "offer_target")
public class SavedOfferTarget implements Persistable<UUID> {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "offer_id", nullable = false, updatable = false)
    private UUID offerId;

    @Column(name = "item_id")
    private UUID itemId;

    @Column(name = "category_id")
    private UUID categoryId;

    @Column(name = "manufacturer_id")
    private UUID manufacturerId;

    private Integer qty;

    @Column(name = "is_reward", nullable = false)
    private boolean reward;

    @Column(precision = 18, scale = 4)
    private BigDecimal price;

    /** The key is always set, so this tells Spring Data to insert instead of looking for the row first. */
    @Transient
    private boolean fresh;

    protected SavedOfferTarget() {
    }

    public SavedOfferTarget(UUID tenantId, UUID offerId, OfferRules.Target target) {
        this.id = Uuids.v7();
        this.tenantId = tenantId;
        this.offerId = offerId;
        this.itemId = target.itemId();
        this.categoryId = target.categoryId();
        this.manufacturerId = target.manufacturerId();
        this.qty = target.qty();
        this.reward = target.reward();
        this.price = target.price();
        this.fresh = true;
    }

    public OfferRules.Target target() {
        return new OfferRules.Target(itemId, categoryId, manufacturerId, qty, reward, price);
    }

    @Override
    public UUID getId() {
        return id;
    }

    @Override
    public boolean isNew() {
        return fresh;
    }

    public UUID getOfferId() {
        return offerId;
    }
}
