package com.setupsworks.marunthagam.modules.returns.domain;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;

/** A person of the shop as the returns screens show them: read only, the identity module owns the table. */
@Entity
@Immutable
@Table(name = "app_user")
public class ReturnStaff {

    @Id
    private UUID id;

    @Column(name = "tenant_id")
    private UUID tenantId;

    @Column(name = "full_name")
    private String fullName;

    protected ReturnStaff() {
    }

    public UUID getId() {
        return id;
    }

    public String getFullName() {
        return fullName;
    }
}
