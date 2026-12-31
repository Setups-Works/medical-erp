package com.setupsworks.marunthagam.modules.accounting.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** Tax deducted or collected on an amount under a section. */
@Entity
@Table(name = "tax_deduction")
public class TaxDeduction extends TenantScopedEntity {

    @Column(name = "section_id", nullable = false, updatable = false)
    private UUID sectionId;

    @Column(name = "ledger_id", nullable = false, updatable = false)
    private UUID ledgerId;

    @Column(name = "deducted_on", nullable = false, updatable = false)
    private LocalDate deductedOn;

    @Column(name = "amount", nullable = false, updatable = false)
    private BigDecimal amount;

    @Column(name = "tax", nullable = false, updatable = false)
    private BigDecimal tax;

    protected TaxDeduction() {
    }

    public TaxDeduction(UUID id, UUID tenantId, UUID sectionId, UUID ledgerId, LocalDate deductedOn,
            BigDecimal amount, BigDecimal tax, UUID by, Instant now) {
        super(id, tenantId, by, now);
        this.sectionId = sectionId;
        this.ledgerId = ledgerId;
        this.deductedOn = deductedOn;
        this.amount = amount;
        this.tax = tax;
    }

    public UUID getSectionId() {
        return sectionId;
    }

    public UUID getLedgerId() {
        return ledgerId;
    }

    public LocalDate getDeductedOn() {
        return deductedOn;
    }

    public BigDecimal getAmount() {
        return amount;
    }

    public BigDecimal getTax() {
        return tax;
    }
}
