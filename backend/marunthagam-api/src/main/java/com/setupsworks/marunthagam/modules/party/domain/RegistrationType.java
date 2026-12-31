package com.setupsworks.marunthagam.modules.party.domain;

import org.hibernate.annotations.Immutable;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A GST registration type to choose from; the same for every tenant, never written here. */
@Entity
@Immutable
@Table(name = "party_registration_type")
public class RegistrationType {

    @Id
    private String code;

    private String label;

    @Column(name = "sort_order")
    private int sortOrder;

    /** REQUIRED, OPTIONAL or NOT_ALLOWED. */
    @Column(name = "gstin_rule")
    private String gstinRule;

    /** Null = not confirmed. */
    @Column(name = "input_credit")
    private Boolean inputCredit;

    private boolean active;

    protected RegistrationType() {
    }

    public boolean needsGstin() {
        return "REQUIRED".equals(gstinRule);
    }

    public boolean forbidsGstin() {
        return "NOT_ALLOWED".equals(gstinRule);
    }

    public String getCode() {
        return code;
    }

    public String getLabel() {
        return label;
    }

    public String getGstinRule() {
        return gstinRule;
    }

    public Boolean getInputCredit() {
        return inputCredit;
    }
}
