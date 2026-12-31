package com.setupsworks.marunthagam.modules.returns.domain;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;

/** A purchase invoice as the returns screens show it: read only, the purchase module owns the table. */
@Entity
@Immutable
@Table(name = "purchase_invoice")
public class BoughtBill {

    @Id
    private UUID id;

    @Column(name = "tenant_id")
    private UUID tenantId;

    @Column(name = "doc_no")
    private String docNo;

    @Column(name = "supplier_invoice_no")
    private String supplierInvoiceNo;

    @Column(name = "input_credit")
    private boolean inputCredit;

    protected BoughtBill() {
    }

    public UUID getId() {
        return id;
    }

    public String getDocNo() {
        return docNo;
    }

    public String getSupplierInvoiceNo() {
        return supplierInvoiceNo;
    }

    /** Whether the GST of this bill was claimed, so a return has to give it back. */
    public boolean isInputCredit() {
        return inputCredit;
    }
}
