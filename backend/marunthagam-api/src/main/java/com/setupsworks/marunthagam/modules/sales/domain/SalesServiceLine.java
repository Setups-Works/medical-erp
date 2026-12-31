package com.setupsworks.marunthagam.modules.sales.domain;

import java.math.BigDecimal;
import java.time.Instant;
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

/** A service on an invoice (POS-26): no medicine, batch or stock. Never changes. */
@Entity
@Table(name = "sales_service_line")
public class SalesServiceLine implements Persistable<UUID> {

    @Embeddable
    public record Service(UUID serviceId, String name, String sacCode, BigDecimal qty, BigDecimal rate, BigDecimal gstRate, boolean gstExempt,
            BigDecimal taxable, BigDecimal cgst, BigDecimal sgst, BigDecimal igst, BigDecimal lineTotal) {
    }

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "branch_id", nullable = false, updatable = false)
    private UUID branchId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "invoice_id", nullable = false, updatable = false)
    private SalesInvoice invoice;

    @Column(name = "line_no", nullable = false, updatable = false)
    private int lineNo;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    @Embedded
    private Service service;

    protected SalesServiceLine() {
    }

    SalesServiceLine(SalesInvoice invoice, int lineNo, Service service) {
        this.id = Uuids.v7();
        this.tenantId = invoice.getTenantId();
        this.branchId = invoice.getBranchId();
        this.invoice = invoice;
        this.lineNo = lineNo;
        this.service = service;
        this.createdAt = invoice.getCreatedAt();
        this.createdBy = invoice.getCreatedBy();
    }

    @Override
    public UUID getId() {
        return id;
    }

    /** Written once, with its bill. */
    @Override
    public boolean isNew() {
        return true;
    }

    public int getLineNo() {
        return lineNo;
    }

    public Service getService() {
        return service;
    }
}
