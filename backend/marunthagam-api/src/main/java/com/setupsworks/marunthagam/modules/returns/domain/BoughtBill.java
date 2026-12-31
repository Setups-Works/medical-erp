package com.setupsworks.marunthagam.modules.returns.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;

/** A purchase invoice as the returns screens show it: read only, the purchase module owns the table. */
@Entity
@Immutable
@Table(name = "purchase_invoice")
public class BoughtBill implements RateNoteBill {

    @Id
    private UUID id;

    @Column(name = "tenant_id")
    private UUID tenantId;

    @Column(name = "branch_id")
    private UUID branchId;

    @Column(name = "doc_no")
    private String docNo;

    @Column(name = "doc_date")
    private LocalDate docDate;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "party_id")
    private ReturnParty party;

    @Column(name = "grand_total")
    private BigDecimal grandTotal;

    private String status;

    @Column(name = "supplier_invoice_no")
    private String supplierInvoiceNo;

    @Column(name = "input_credit")
    private boolean inputCredit;

    protected BoughtBill() {
    }

    @Override
    public String getPartyName() {
        return party.getName();
    }

    @Override
    public UUID getBranchId() {
        return branchId;
    }

    @Override
    public LocalDate getDocDate() {
        return docDate;
    }

    public ReturnParty getParty() {
        return party;
    }

    @Override
    public BigDecimal getGrandTotal() {
        return grandTotal;
    }

    @Override
    public UUID getId() {
        return id;
    }

    @Override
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
