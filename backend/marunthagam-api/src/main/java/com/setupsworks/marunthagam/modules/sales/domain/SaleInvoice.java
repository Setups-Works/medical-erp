package com.setupsworks.marunthagam.modules.sales.domain;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.Immutable;

/** The invoice that billed other sales documents. Read only: {@code SalesInvoiceService} keeps it. */
@Entity
@Immutable
@Table(name = "sales_invoice")
@BatchSize(size = 100)
public class SaleInvoice {

    @Id
    private UUID id;

    @Column(name = "tenant_id")
    private UUID tenantId;

    @Column(name = "doc_no")
    private String docNo;

    private String status;

    @Column(name = "idempotency_key")
    private UUID idempotencyKey;

    protected SaleInvoice() {
    }

    public UUID getId() {
        return id;
    }

    public String getDocNo() {
        return docNo;
    }

    public boolean isLive() {
        return !"CANCELLED".equals(status);
    }
}
