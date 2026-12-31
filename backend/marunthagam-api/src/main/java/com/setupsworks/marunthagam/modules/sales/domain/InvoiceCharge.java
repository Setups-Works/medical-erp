package com.setupsworks.marunthagam.modules.sales.domain;

import java.math.BigDecimal;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import org.springframework.data.domain.Persistable;

/** An additional charge of an invoice (DOC-06), such as freight. Never changes. */
@Entity
@Table(name = "sales_invoice_charge")
public class InvoiceCharge implements Persistable<UUID> {

    /** {@code kind}: a code of the {@code invoice_charge_kind} list. {@code amount} is before GST. */
    @Embeddable
    public record Billed(String kind, BigDecimal amount, @Column(name = "gst_rate") BigDecimal gstRate,
            @Column(name = "gst_amount") BigDecimal gstAmount) {
    }

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "invoice_id", nullable = false, updatable = false)
    private SalesInvoice invoice;

    @Embedded
    private Billed billed;

    protected InvoiceCharge() {
    }

    InvoiceCharge(SalesInvoice invoice, Billed billed) {
        this.id = Uuids.v7();
        this.tenantId = invoice.getTenantId();
        this.invoice = invoice;
        this.billed = billed;
    }

    @Override
    public UUID getId() {
        return id;
    }

    /** Written once, with its invoice. */
    @Override
    public boolean isNew() {
        return true;
    }

    public Billed getBilled() {
        return billed;
    }
}
