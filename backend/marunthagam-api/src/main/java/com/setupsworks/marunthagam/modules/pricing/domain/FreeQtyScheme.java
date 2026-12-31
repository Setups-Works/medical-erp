package com.setupsworks.marunthagam.modules.pricing.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

/** "Buy 10, get 1 free" for one medicine (PRC-04). The medicine is fixed. Never deleted, only switched off. */
@Entity
@Table(name = "free_qty_scheme")
public class FreeQtyScheme extends TenantScopedEntity {

    @Column(name = "item_id", nullable = false, updatable = false)
    private UUID itemId;

    @Enumerated(EnumType.STRING)
    @Column(name = "applies_to", nullable = false)
    private SchemeUse appliesTo;

    @Column(name = "buy_qty", nullable = false, precision = 14, scale = 3)
    private BigDecimal buyQty;

    @Column(name = "free_qty", nullable = false, precision = 14, scale = 3)
    private BigDecimal freeQty;

    @Column(name = "valid_from", nullable = false)
    private LocalDate validFrom;

    @Column(name = "valid_to")
    private LocalDate validTo;

    @Column(nullable = false)
    private boolean active;

    private String notes;

    protected FreeQtyScheme() {
    }

    public FreeQtyScheme(UUID tenantId, FreeQtyTerms terms, UUID by, Instant now) {
        super(tenantId, by, now);
        this.itemId = terms.itemId();
        set(terms);
    }

    public void change(FreeQtyTerms terms, UUID by, Instant now) {
        set(terms);
        touched(by, now);
    }

    private void set(FreeQtyTerms t) {
        this.appliesTo = t.appliesTo();
        this.buyQty = t.buyQty();
        this.freeQty = t.freeQty();
        this.validFrom = t.validFrom();
        this.validTo = t.validTo();
        this.active = t.active();
        this.notes = t.notes();
    }

    public FreeQtyTerms terms() {
        return new FreeQtyTerms(itemId, appliesTo, buyQty, freeQty, validFrom, validTo, active, notes);
    }

    public SchemeState stateOn(LocalDate day) {
        return FreeQtyRules.state(active, validFrom, validTo, day);
    }

    public UUID getItemId() {
        return itemId;
    }

    public SchemeUse getAppliesTo() {
        return appliesTo;
    }

    public BigDecimal getBuyQty() {
        return buyQty;
    }

    public BigDecimal getFreeQty() {
        return freeQty;
    }

    public LocalDate getValidFrom() {
        return validFrom;
    }

    public LocalDate getValidTo() {
        return validTo;
    }

    public boolean isActive() {
        return active;
    }

    public String getNotes() {
        return notes;
    }
}
