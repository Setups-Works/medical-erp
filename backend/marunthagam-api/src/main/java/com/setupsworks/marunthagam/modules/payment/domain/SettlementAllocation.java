package com.setupsworks.marunthagam.modules.payment.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.MappedSuperclass;

/** The part of a payment or receipt that settles one bill. Written with its document, never changed or deleted. */
@MappedSuperclass
public abstract class SettlementAllocation extends TenantScopedEntity {

    /** The payment or receipt; the subclass names the column. */
    @Column(name = "document_id", nullable = false, updatable = false)
    private UUID documentId;

    @Column(name = "invoice_id", nullable = false, updatable = false)
    private UUID invoiceId;

    @Column(nullable = false, updatable = false)
    private BigDecimal amount;

    protected SettlementAllocation() {
    }

    protected SettlementAllocation(SettlementDocument document, UUID invoiceId, BigDecimal amount, UUID by,
            Instant now) {
        super(document.getTenantId(), by, now);
        this.documentId = document.getId();
        this.invoiceId = invoiceId;
        this.amount = amount;
    }

    public UUID getDocumentId() {
        return documentId;
    }

    public UUID getInvoiceId() {
        return invoiceId;
    }

    public BigDecimal getAmount() {
        return amount;
    }
}
