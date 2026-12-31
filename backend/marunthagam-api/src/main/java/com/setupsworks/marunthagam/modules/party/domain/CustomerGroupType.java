package com.setupsworks.marunthagam.modules.party.domain;

import org.hibernate.annotations.Immutable;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A kind of customer group to choose from; the same for every tenant, never written here. */
@Entity
@Immutable
@Table(name = "party_group_type")
public class CustomerGroupType {

    @Id
    private String code;

    private String label;

    @Column(name = "sort_order")
    private int sortOrder;

    protected CustomerGroupType() {
    }

    public String getCode() {
        return code;
    }

    public String getLabel() {
        return label;
    }
}
