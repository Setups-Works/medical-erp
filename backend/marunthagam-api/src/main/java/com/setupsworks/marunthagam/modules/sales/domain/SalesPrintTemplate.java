package com.setupsworks.marunthagam.modules.sales.domain;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;

/** A paper layout the business may print invoices on. Read only: it is set up with the business. */
@Entity
@Immutable
@Table(name = "sales_print_template")
public class SalesPrintTemplate {

    @Id
    private UUID id;

    @Column(name = "tenant_id")
    private UUID tenantId;

    private String code;

    private String name;

    @Column(name = "paper_size")
    private String paperSize;

    private boolean active;

    protected SalesPrintTemplate() {
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public String getPaperSize() {
        return paperSize;
    }
}
