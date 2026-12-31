package com.setupsworks.marunthagam.modules.payment.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.AttributeOverride;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** What a receipt settles of one sales invoice, with the invoice's number and day so the receipt always reads the same. */
@Entity
@Table(name = "customer_receipt_allocation")
@AttributeOverride(name = "documentId", column = @Column(name = "receipt_id", nullable = false, updatable = false))
public class CustomerReceiptAllocation extends SettlementAllocation {

    /** The only kind of bill there is so far. */
    @Column(name = "doc_type", nullable = false, updatable = false)
    private String billType;

    @Column(name = "doc_no", nullable = false, updatable = false)
    private String docNo;

    @Column(name = "doc_date", nullable = false, updatable = false)
    private LocalDate docDate;

    protected CustomerReceiptAllocation() {
    }

    public CustomerReceiptAllocation(CustomerReceipt receipt, UUID invoiceId, BigDecimal amount, String docNo,
            LocalDate docDate, UUID by, Instant now) {
        super(receipt, invoiceId, amount, by, now);
        this.billType = "SALES_INVOICE";
        this.docNo = docNo;
        this.docDate = docDate;
    }

    public String getDocNo() {
        return docNo;
    }

    public LocalDate getDocDate() {
        return docDate;
    }
}
