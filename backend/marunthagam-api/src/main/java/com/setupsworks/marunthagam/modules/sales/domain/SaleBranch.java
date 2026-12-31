package com.setupsworks.marunthagam.modules.sales.domain;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.Immutable;

/** A branch as sales shows it. Read only: tenancy keeps it. */
@Entity
@Immutable
@Table(name = "branch")
@BatchSize(size = 100)
public class SaleBranch {

    @Id
    private UUID id;

    @Column(name = "tenant_id")
    private UUID tenantId;

    private String name;

    protected SaleBranch() {
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }
}
