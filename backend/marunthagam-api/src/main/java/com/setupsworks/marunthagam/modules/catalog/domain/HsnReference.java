package com.setupsworks.marunthagam.modules.catalog.domain;

import org.hibernate.annotations.Immutable;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A common pharmacy HSN code, the same for every tenant; filled by migrations, never written here. */
@Entity
@Immutable
@Table(name = "hsn_reference")
public class HsnReference {

    @Id
    private String code;

    private String description;

    @Column(name = "sort_order")
    private int place;

    protected HsnReference() {
    }

    public String getCode() {
        return code;
    }

    public String getDescription() {
        return description;
    }
}
