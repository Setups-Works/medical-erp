package com.setupsworks.marunthagam.modules.sales.domain;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.Immutable;

/** The customer a sales document is about. Read only: the party module keeps it. */
@Entity
@Immutable
@Table(name = "party")
@BatchSize(size = 100)
public class SaleParty {

    @Id
    private UUID id;

    @Column(name = "tenant_id")
    private UUID tenantId;

    private String code;

    private String name;

    protected SaleParty() {
    }

    public UUID getId() {
        return id;
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }
}
