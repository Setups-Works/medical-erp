package com.setupsworks.marunthagam.modules.sales.domain;

import java.math.BigDecimal;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** One way an invoice was paid. Never changes. */
@Entity
@Table(name = "sales_payment")
public class SalesPayment extends TenantScopedEntity {

    /** {@code terminalId}: the card machine that took it, when one was chosen. */
    @Embeddable
    public record Taken(String tender, BigDecimal amount, String reference, UUID terminalId) {
    }

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "invoice_id", nullable = false, updatable = false)
    private SalesInvoice invoice;

    @Column(name = "branch_id", nullable = false, updatable = false)
    private UUID branchId;

    @Column(name = "line_no", nullable = false, updatable = false)
    private int lineNo;

    @Embedded
    private Taken taken;

    protected SalesPayment() {
    }

    SalesPayment(SalesInvoice invoice, int lineNo, Taken taken) {
        super(invoice.getTenantId(), invoice.getCreatedBy(), invoice.getCreatedAt());
        this.invoice = invoice;
        this.branchId = invoice.getBranchId();
        this.lineNo = lineNo;
        this.taken = taken;
    }

    public Taken getTaken() {
        return taken;
    }
}
