package com.setupsworks.marunthagam.modules.compliance.domain;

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

/**
 * The ceiling price of a medicine for a period, as an NPPA notification gives it (CMP-12). A saved entry is never edited
 * or deleted: ending it is the only change.
 */
@Entity
@Table(name = "compliance_ceiling_price")
public class CeilingPrice extends TenantScopedEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "item_id", nullable = false, updatable = false)
    private ComplianceMedicine item;

    @Column(name = "ceiling_price", nullable = false, updatable = false)
    private BigDecimal price;

    @Column(name = "valid_from", nullable = false, updatable = false)
    private LocalDate validFrom;

    /** The last day it applies; null while it is open-ended. */
    @Column(name = "valid_to")
    private LocalDate validTo;

    @Column(name = "notification_no", nullable = false, updatable = false)
    private String notificationNo;

    @Column(name = "notification_date", nullable = false, updatable = false)
    private LocalDate notificationDate;

    @Column(updatable = false)
    private String note;

    @Column(name = "idempotency_key", updatable = false)
    private UUID idempotencyKey;

    protected CeilingPrice() {
    }

    /** {@code price} has 4 decimals; texts are already tidied. */
    public CeilingPrice(UUID tenantId, ComplianceMedicine item, BigDecimal price, LocalDate validFrom,
            String notificationNo, LocalDate notificationDate, String note, UUID idempotencyKey, UUID by, Instant now) {
        super(tenantId, by, now);
        this.item = item;
        this.price = price;
        this.validFrom = validFrom;
        this.notificationNo = notificationNo;
        this.notificationDate = notificationDate;
        this.note = note;
        this.idempotencyKey = idempotencyKey;
    }

    public void end(LocalDate lastDay, UUID by, Instant now) {
        this.validTo = lastDay;
        touched(by, now);
    }

    public ComplianceMedicine getItem() {
        return item;
    }

    public BigDecimal getPrice() {
        return price;
    }

    public LocalDate getValidFrom() {
        return validFrom;
    }

    public LocalDate getValidTo() {
        return validTo;
    }

    public String getNotificationNo() {
        return notificationNo;
    }

    public LocalDate getNotificationDate() {
        return notificationDate;
    }

    public String getNote() {
        return note;
    }
}
