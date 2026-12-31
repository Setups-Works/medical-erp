package com.setupsworks.marunthagam.modules.sales.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** A retailer who holds our stock and sells it on (WHS-18). Bills and returns before {@code startDate} are not counted. */
@Entity
@Table(name = "sub_stockist")
public class SubStockist extends TenantScopedEntity {

    /** Checked by the service. {@code commissionPercent}: null while none is agreed. */
    public record Terms(LocalDate startDate, BigDecimal commissionPercent, String territory, String notes, boolean active) {
    }

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "party_id", nullable = false, updatable = false)
    private SaleParty party;

    @Column(name = "start_date", nullable = false)
    private LocalDate startDate;

    @Column(name = "commission_percent")
    private BigDecimal commissionPercent;

    private String territory;

    private String notes;

    @Column(nullable = false)
    private boolean active;

    protected SubStockist() {
    }

    public SubStockist(UUID tenantId, SaleParty party, Terms terms, UUID by, Instant now) {
        super(tenantId, by, now);
        this.party = party;
        put(terms);
    }

    public void change(Terms terms, UUID by, Instant now) {
        touched(by, now);
        put(terms);
    }

    private void put(Terms t) {
        this.startDate = t.startDate();
        this.commissionPercent = t.commissionPercent();
        this.territory = t.territory();
        this.notes = t.notes();
        this.active = t.active();
    }

    public UUID getPartyId() {
        return party.getId();
    }

    public String getName() {
        return party.getName();
    }

    public LocalDate getStartDate() {
        return startDate;
    }

    public BigDecimal getCommissionPercent() {
        return commissionPercent;
    }

    public String getTerritory() {
        return territory;
    }

    public String getNotes() {
        return notes;
    }

    public boolean isActive() {
        return active;
    }
}
