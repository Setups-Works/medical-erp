package com.setupsworks.marunthagam.modules.catalog.domain;

import org.hibernate.annotations.Immutable;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A salt whose US name differs (paracetamol: acetaminophen), in lower case; the same for every tenant, never written here. */
@Entity
@Immutable
@Table(name = "drug_name_map")
public class DrugName {

    @Id
    @Column(name = "inn_name")
    private String innName;

    @Column(name = "us_name")
    private String usName;

    protected DrugName() {
    }

    public String getInnName() {
        return innName;
    }

    public String getUsName() {
        return usName;
    }
}
