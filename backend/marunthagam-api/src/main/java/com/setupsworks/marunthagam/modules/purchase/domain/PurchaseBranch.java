package com.setupsworks.marunthagam.modules.purchase.domain;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;

/** A branch as purchase documents show it. Read only: tenancy owns the table. */
@Entity
@Immutable
@Table(name = "branch")
public class PurchaseBranch {

    @Id
    private UUID id;

    @Column(name = "tenant_id")
    private UUID tenantId;

    @Column(name = "name")
    private String name;

    protected PurchaseBranch() {
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public String getName() {
        return name;
    }
}
