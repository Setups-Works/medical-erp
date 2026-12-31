package com.setupsworks.marunthagam.modules.sales.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;

/** A document the print designer can shape: reference data, read only. */
@Entity
@Immutable
@Table(name = "print_document_type")
public class PrintDocumentType {

    @Id
    private String code;

    private String label;

    @Column(name = "sort_order")
    private int sortOrder;

    protected PrintDocumentType() {
    }

    public String getCode() {
        return code;
    }

    public String getLabel() {
        return label;
    }
}
