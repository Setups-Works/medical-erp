package com.setupsworks.marunthagam.modules.pricing.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;

import org.springframework.data.domain.Persistable;

/** What one offer took off one posted bill: the usage report and the limits count these. Written once. */
@Entity
@Table(name = "offer_use")
public class OfferUse implements Persistable<UUID> {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "branch_id", nullable = false, updatable = false)
    private UUID branchId;

    @Column(name = "offer_id", nullable = false, updatable = false)
    private UUID offerId;

    /** A bill of the sales module. */
    @Column(name = "invoice_id", nullable = false, updatable = false)
    private UUID invoiceId;

    /** Only a customer merge changes it. */
    @Column(name = "party_id")
    private UUID partyId;

    @Column(name = "used_on", nullable = false, updatable = false)
    private LocalDate usedOn;

    @Column(name = "offer_name", nullable = false, updatable = false)
    private String offerName;

    @Column(nullable = false, updatable = false, precision = 18, scale = 4)
    private BigDecimal discount;

    @Column(name = "bill_total", nullable = false, updatable = false, precision = 18, scale = 4)
    private BigDecimal billTotal;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    /** The key is always set, so this tells Spring Data to insert instead of looking for the row first. */
    @Transient
    private boolean fresh;

    protected OfferUse() {
    }

    /** The bill the offer was used on. {@code partyId} is null for a customer nobody named. */
    public record Bill(UUID tenantId, UUID branchId, UUID invoiceId, UUID partyId, LocalDate on, BigDecimal total) {
    }

    public OfferUse(Bill bill, UUID offerId, String offerName, BigDecimal discount, UUID by, Instant now) {
        this.id = Uuids.v7();
        this.tenantId = bill.tenantId();
        this.branchId = bill.branchId();
        this.invoiceId = bill.invoiceId();
        this.partyId = bill.partyId();
        this.usedOn = bill.on();
        this.billTotal = bill.total();
        this.offerId = offerId;
        this.offerName = offerName;
        this.discount = discount;
        this.createdAt = now.truncatedTo(ChronoUnit.MICROS);
        this.createdBy = by;
        this.fresh = true;
    }

    @Override
    public UUID getId() {
        return id;
    }

    @Override
    public boolean isNew() {
        return fresh;
    }
}
