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

/** A sales invoice as the returns screens show it: read only, the sales module owns the table. */
@Entity
@Immutable
@Table(name = "sales_invoice")
public class SoldBill implements RateNoteBill {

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

    /** Null for a counter sale without a customer account. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "party_id")
    private ReturnParty party;

    @Column(name = "customer_name")
    private String customerName;

    @Column(name = "customer_gstin")
    private String customerGstin;

    @Column(name = "grand_total")
    private BigDecimal grandTotal;

    private String status;

    protected SoldBill() {
    }

    /** The name on the bill, or else the customer's name. */
    @Override
    public String getPartyName() {
        return customerName != null || party == null ? customerName : party.getName();
    }

    @Override
    public UUID getId() {
        return id;
    }

    @Override
    public UUID getBranchId() {
        return branchId;
    }

    @Override
    public String getDocNo() {
        return docNo;
    }

    @Override
    public LocalDate getDocDate() {
        return docDate;
    }

    public ReturnParty getParty() {
        return party;
    }

    public String getCustomerGstin() {
        return customerGstin;
    }

    @Override
    public BigDecimal getGrandTotal() {
        return grandTotal;
    }
}
