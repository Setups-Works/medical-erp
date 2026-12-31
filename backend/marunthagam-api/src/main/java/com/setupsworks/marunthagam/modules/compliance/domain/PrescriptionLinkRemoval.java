package com.setupsworks.marunthagam.modules.compliance.domain;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;

import org.springframework.data.domain.Persistable;

/** A sale a prescription was linked to by mistake, and why it was taken off. Written once, never changed. */
@Entity
@Table(name = "prescription_link_removal")
public class PrescriptionLinkRemoval implements Persistable<UUID> {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "prescription_id", nullable = false, updatable = false)
    private UUID prescriptionId;

    @Column(name = "invoice_id", nullable = false, updatable = false)
    private UUID invoiceId;

    @Column(name = "invoice_number_snapshot", nullable = false, updatable = false)
    private String invoiceNumber;

    @Column(nullable = false, updatable = false)
    private String reason;

    @Column(name = "linked_at", nullable = false, updatable = false)
    private Instant linkedAt;

    @Column(name = "removed_at", nullable = false, updatable = false)
    private Instant removedAt;

    @Column(name = "removed_by", nullable = false, updatable = false)
    private UUID removedBy;

    @Transient
    private boolean fresh;

    protected PrescriptionLinkRemoval() {
    }

    /** Copies the link the prescription still has. */
    public PrescriptionLinkRemoval(Prescription linked, String reason, UUID by, Instant now) {
        this.id = Uuids.v7();
        this.tenantId = linked.getTenantId();
        this.prescriptionId = linked.getId();
        this.invoiceId = linked.getInvoiceId();
        this.invoiceNumber = linked.getInvoiceNumber();
        this.linkedAt = linked.getLinkedAt();
        this.reason = reason;
        this.removedAt = now.truncatedTo(ChronoUnit.MICROS); // what PostgreSQL keeps
        this.removedBy = by;
        this.fresh = true;
    }

    @Override
    public UUID getId() {
        return id;
    }

    /** The key is always set, so Spring Data would otherwise look for the row before inserting it. */
    @Override
    public boolean isNew() {
        return fresh;
    }

    public String getInvoiceNumber() {
        return invoiceNumber;
    }

    public String getReason() {
        return reason;
    }

    public Instant getRemovedAt() {
        return removedAt;
    }

    public UUID getRemovedBy() {
        return removedBy;
    }
}
