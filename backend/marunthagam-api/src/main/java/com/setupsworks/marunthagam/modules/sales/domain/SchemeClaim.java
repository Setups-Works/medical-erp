package com.setupsworks.marunthagam.modules.sales.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** Free goods of a period claimed from the manufacturer (WHS-14). Its id is made by the screen. A settled claim is not changed. */
@Entity
@Table(name = "scheme_claim")
public class SchemeClaim extends TenantScopedEntity {

    public enum Status {
        SUBMITTED, SETTLED
    }

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "manufacturer_id", nullable = false, updatable = false)
    private SaleManufacturer manufacturer;

    @Column(name = "from_date", nullable = false, updatable = false)
    private LocalDate from;

    @Column(name = "to_date", nullable = false, updatable = false)
    private LocalDate to;

    @Column(nullable = false, updatable = false)
    private BigDecimal claimed;

    private BigDecimal received;

    private String reference;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    protected SchemeClaim() {
    }

    public SchemeClaim(UUID id, UUID tenantId, SaleManufacturer manufacturer, LocalDate from, LocalDate to, BigDecimal claimed,
            UUID by, Instant now) {
        super(id, tenantId, by, now);
        this.manufacturer = manufacturer;
        this.from = from;
        this.to = to;
        this.claimed = claimed;
        this.status = Status.SUBMITTED;
    }

    public void settle(BigDecimal received, String reference, UUID by, Instant now) {
        touched(by, now);
        this.received = received;
        this.reference = reference;
        this.status = Status.SETTLED;
    }

    public String getManufacturerName() {
        return manufacturer.getName();
    }

    /** What is still open: all of it until the manufacturer answers. */
    public BigDecimal getDifference() {
        return received == null ? claimed : claimed.subtract(received);
    }

    public LocalDate getFrom() {
        return from;
    }

    public LocalDate getTo() {
        return to;
    }

    public BigDecimal getClaimed() {
        return claimed;
    }

    public BigDecimal getReceived() {
        return received;
    }

    public String getReference() {
        return reference;
    }

    public Status getStatus() {
        return status;
    }
}
