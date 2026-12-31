package com.setupsworks.marunthagam.modules.taxation.domain;

import java.io.Serializable;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;

/** A purchase whose input tax credit the business says not to take (GST-10), and why. Written by the repository. */
@Entity
@IdClass(ItcBlock.Key.class)
@Table(name = "gst_itc_block")
public class ItcBlock {

    public record Key(UUID tenantId, UUID purchaseInvoiceId) implements Serializable {
    }

    @Id
    @Column(name = "tenant_id")
    private UUID tenantId;

    @Id
    @Column(name = "purchase_invoice_id")
    private UUID purchaseInvoiceId;

    private String reason;

    protected ItcBlock() {
    }

    public UUID getPurchaseInvoiceId() {
        return purchaseInvoiceId;
    }

    public String getReason() {
        return reason;
    }
}
