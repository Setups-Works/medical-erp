package com.setupsworks.marunthagam.modules.sales.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;

/** A field a printed document can show: reference data, read only. */
@Entity
@Immutable
@Table(name = "print_field")
@IdClass(PrintField.Key.class)
public class PrintField {

    public record Key(String docType, String code) {
    }

    @Id
    @Column(name = "doc_type")
    private String docType;

    @Id
    private String code;

    private String label;

    @Column(name = "default_on")
    private boolean defaultOn;

    @Column(name = "sort_order")
    private int sortOrder;

    protected PrintField() {
    }

    public String getDocType() {
        return docType;
    }

    public String getCode() {
        return code;
    }

    public String getLabel() {
        return label;
    }

    public boolean isDefaultOn() {
        return defaultOn;
    }
}
