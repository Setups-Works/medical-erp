package com.setupsworks.marunthagam.modules.returns.domain;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;

/** A branch as the returns screens show it: read only, the tenancy module owns the table. */
@Entity
@Immutable
@Table(name = "branch")
public class ReturnPlace {

    @Id
    private UUID id;

    @Column(name = "tenant_id")
    private UUID tenantId;

    private String name;

    protected ReturnPlace() {
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }
}
