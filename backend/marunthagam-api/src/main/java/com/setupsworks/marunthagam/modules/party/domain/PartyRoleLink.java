package com.setupsworks.marunthagam.modules.party.domain;

import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** A supplier and a customer that are the same business (PTY-25). A party is in one link at most. */
@Entity
@Table(name = "party_role_link")
public class PartyRoleLink extends TenantScopedEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "supplier_id", nullable = false, updatable = false)
    private Party supplier;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "customer_id", nullable = false, updatable = false)
    private Party customer;

    protected PartyRoleLink() {
    }

    public PartyRoleLink(Party supplier, Party customer, UUID by, Instant now) {
        super(supplier.getTenantId(), by, now);
        this.supplier = supplier;
        this.customer = customer;
    }

    public Party getSupplier() {
        return supplier;
    }

    public Party getCustomer() {
        return customer;
    }
}
