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

/**
 * A trade scheme (PRC-05, PRC-10, WHS-08). Its kind, medicine and retailer are fixed. Never deleted, only switched off.
 * The rules are in {@link TradeSchemeRules}.
 */
@Entity
@Table(name = "trade_scheme")
public class TradeScheme extends TenantScopedEntity {

    @Column(nullable = false)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private TradeSchemeKind kind;

    @Column(name = "item_id", updatable = false)
    private UUID itemId;

    /** A retailer of the party module; null for every customer. */
    @Column(name = "party_id", updatable = false)
    private UUID partyId;

    @Column(name = "min_spend", precision = 18, scale = 4)
    private BigDecimal minSpend;

    @Column(name = "discount_pct", precision = 5, scale = 2)
    private BigDecimal discountPct;

    @Column(name = "free_item_id")
    private UUID freeItemId;

    @Column(name = "free_qty", precision = 14, scale = 3)
    private BigDecimal freeQty;

    @Column(name = "valid_from", nullable = false)
    private LocalDate validFrom;

    @Column(name = "valid_to")
    private LocalDate validTo;

    @Column(nullable = false)
    private boolean active;

    private String notes;

    protected TradeScheme() {
    }

    public TradeScheme(UUID tenantId, TradeSchemeTerms terms, UUID by, Instant now) {
        super(tenantId, by, now);
        this.kind = terms.kind();
        this.itemId = terms.itemId();
        this.partyId = terms.partyId();
        set(terms);
    }

    public void change(TradeSchemeTerms terms, UUID by, Instant now) {
        set(terms);
        touched(by, now);
    }

    private void set(TradeSchemeTerms t) {
        this.name = t.name();
        this.minSpend = t.minSpend();
        this.discountPct = t.discountPct();
        this.freeItemId = t.freeItemId();
        this.freeQty = t.freeQty();
        this.validFrom = t.validFrom();
        this.validTo = t.validTo();
        this.active = t.active();
        this.notes = t.notes();
    }

    public TradeSchemeTerms terms() {
        return new TradeSchemeTerms(name, kind, itemId, partyId, minSpend, discountPct, freeItemId, freeQty, validFrom,
                validTo, active, notes);
    }

    /** What {@link TradeSchemeRules} works with. */
    public TradeSchemeRules.Scheme rule() {
        return new TradeSchemeRules.Scheme(getId(), name, kind, itemId, partyId, minSpend, discountPct, freeItemId, freeQty,
                validFrom, validTo, active);
    }

    public SchemeState stateOn(LocalDate day) {
        return TradeSchemeRules.state(active, validFrom, validTo, day);
    }

    public String getName() {
        return name;
    }

    public TradeSchemeKind getKind() {
        return kind;
    }

    public UUID getItemId() {
        return itemId;
    }

    public UUID getPartyId() {
        return partyId;
    }

    public BigDecimal getMinSpend() {
        return minSpend;
    }

    public BigDecimal getDiscountPct() {
        return discountPct;
    }

    public UUID getFreeItemId() {
        return freeItemId;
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
