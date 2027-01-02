package com.setupsworks.marunthagam.modules.purchase.domain;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;

/** A person as purchase documents name them. Read only: identity owns the table. */
@Entity
@Immutable
@Table(name = "app_user")
public class PurchaseStaff {

    @Id
    private UUID id;

    @Column(name = "tenant_id")
    private UUID tenantId;

    @Column(name = "full_name")
    private String fullName;

    protected PurchaseStaff() {
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public String getFullName() {
        return fullName;
    }
}
