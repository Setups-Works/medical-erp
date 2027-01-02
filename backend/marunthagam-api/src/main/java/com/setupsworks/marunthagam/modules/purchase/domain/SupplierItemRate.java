package com.setupsworks.marunthagam.modules.purchase.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** The rate agreed with a supplier for a medicine (PTY-11); one per supplier and medicine. */
@Entity
@Table(name = "supplier_item_rate")
public class SupplierItemRate extends TenantScopedEntity {

    @Column(name = "party_id", nullable = false)
    private UUID supplierId;

    @Column(name = "item_id", nullable = false, updatable = false)
    private UUID itemId;

    @Column(name = "agreed_rate", nullable = false)
    private BigDecimal agreedRate;

    protected SupplierItemRate() {
    }

    public SupplierItemRate(UUID tenantId, UUID supplierId, UUID itemId, BigDecimal agreedRate, UUID by,
            Instant now) {
        super(tenantId, by, now);
        this.supplierId = supplierId;
        this.itemId = itemId;
        this.agreedRate = agreedRate;
    }

    public void changeRate(BigDecimal rate, UUID by, Instant now) {
        this.agreedRate = rate;
        touched(by, now);
    }

    public UUID getSupplierId() {
        return supplierId;
    }

    public UUID getItemId() {
        return itemId;
    }

    public BigDecimal getAgreedRate() {
        return agreedRate;
    }
}
