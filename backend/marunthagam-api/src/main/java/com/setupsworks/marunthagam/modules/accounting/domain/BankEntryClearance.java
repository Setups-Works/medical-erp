package com.setupsworks.marunthagam.modules.accounting.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** The mark that the bank has passed one entry of a bank ledger. Taking the mark back removes the row. */
@Entity
@Table(name = "bank_entry_clearance")
public class BankEntryClearance extends TenantScopedEntity {

    @Column(name = "voucher_entry_id", nullable = false, updatable = false)
    private UUID entryId;

    @Column(name = "cleared_on", nullable = false, updatable = false)
    private LocalDate clearedOn;

    protected BankEntryClearance() {
    }

    public BankEntryClearance(UUID tenantId, UUID entryId, LocalDate clearedOn, UUID by, Instant now) {
        super(tenantId, by, now);
        this.entryId = entryId;
        this.clearedOn = clearedOn;
    }
}
