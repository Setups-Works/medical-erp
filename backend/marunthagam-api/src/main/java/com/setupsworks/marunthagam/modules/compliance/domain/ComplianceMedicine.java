package com.setupsworks.marunthagam.modules.compliance.domain;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;

/** A medicine as the compliance lists show it: read only, the catalog module owns the table. */
@Entity
@Immutable
@Table(name = "item")
public class ComplianceMedicine {

    @Id
    private UUID id;

    @Column(name = "tenant_id")
    private UUID tenantId;

    private String name;

    protected ComplianceMedicine() {
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }
}
