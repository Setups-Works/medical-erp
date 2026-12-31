package com.setupsworks.marunthagam.modules.sales.domain;

import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import org.springframework.data.domain.Persistable;

/** A safety warning somebody confirmed on a bill (CMP-13). Never changes. */
@Entity
@Table(name = "sales_safety_ack")
public class SalesSafetyAck implements Persistable<UUID> {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "branch_id", nullable = false, updatable = false)
    private UUID branchId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "invoice_id", nullable = false, updatable = false)
    private SalesInvoice invoice;

    @Column(nullable = false, updatable = false)
    private String kind;

    @Column(nullable = false, updatable = false)
    private String medicines;

    @Column(name = "acknowledged_by", nullable = false, updatable = false)
    private UUID acknowledgedBy;

    @Column(name = "acknowledged_at", nullable = false, updatable = false)
    private Instant acknowledgedAt;

    protected SalesSafetyAck() {
    }

    SalesSafetyAck(SalesInvoice invoice, String kind, String medicines) {
        this.id = Uuids.v7();
        this.tenantId = invoice.getTenantId();
        this.branchId = invoice.getBranchId();
        this.invoice = invoice;
        this.kind = kind;
        this.medicines = medicines;
        this.acknowledgedBy = invoice.getCreatedBy();
        this.acknowledgedAt = invoice.getCreatedAt();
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
}
