package com.setupsworks.marunthagam.modules.returns.domain;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;

/** A supplier or customer as the returns screens show it: read only, the party module owns the table. */
@Entity
@Immutable
@Table(name = "party")
public class ReturnParty {

    @Id
    private UUID id;

    @Column(name = "tenant_id")
    private UUID tenantId;

    private String code;

    private String name;

    /** SUPPLIER, CUSTOMER, RETAILER or DOCTOR. */
    @Column(name = "party_type")
    private String partyType;

    protected ReturnParty() {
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
