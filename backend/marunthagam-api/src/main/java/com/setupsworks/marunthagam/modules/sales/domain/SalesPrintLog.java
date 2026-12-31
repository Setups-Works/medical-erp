package com.setupsworks.marunthagam.modules.sales.domain;

import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** One paper copy of an invoice: copy 1 is the original, the later ones are duplicates. Never changes. */
@Entity
@Table(name = "sales_print_log")
public class SalesPrintLog extends TenantScopedEntity {

    @Column(name = "branch_id", nullable = false, updatable = false)
    private UUID branchId;

    @Column(name = "invoice_id", nullable = false, updatable = false)
    private UUID invoiceId;

    @Column(name = "copy_no", nullable = false, updatable = false)
    private int copyNo;

    @Column(nullable = false, updatable = false)
    private String template;

    @Column(name = "printed_by", updatable = false)
    private UUID printedBy;

    @Column(name = "printed_at", nullable = false, updatable = false)
    private Instant printedAt;

    @Column(name = "idempotency_key", updatable = false)
    private UUID idempotencyKey;

    protected SalesPrintLog() {
    }

    public SalesPrintLog(SalesInvoice invoice, int copyNo, String template, UUID idempotencyKey, UUID by, Instant now) {
        super(invoice.getTenantId(), by, now);
        this.branchId = invoice.getBranchId();
        this.invoiceId = invoice.getId();
        this.copyNo = copyNo;
        this.template = template;
        this.printedBy = by;
        this.printedAt = getCreatedAt();
        this.idempotencyKey = idempotencyKey;
    }
}
