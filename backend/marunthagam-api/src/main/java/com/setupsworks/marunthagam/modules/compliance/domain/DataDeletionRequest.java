package com.setupsworks.marunthagam.modules.compliance.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

/** A patient asks for their data to be deleted (CMP-07, DPDP Act 2023). Decided once; one open request per customer. */
@Entity
@Table(name = "data_deletion_request")
public class DataDeletionRequest extends TenantScopedEntity {

    @Column(name = "customer_id", nullable = false, updatable = false)
    private UUID customerId;

    @Column(name = "requested_on", nullable = false, updatable = false)
    private LocalDate requestedOn;

    @Column(updatable = false)
    private String note;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private DeletionStatus status = DeletionStatus.OPEN;

    @Column(name = "decision_note")
    private String decisionNote;

    @Column(name = "decided_at")
    private Instant decidedAt;

    @Column(name = "decided_by")
    private UUID decidedBy;

    protected DataDeletionRequest() {
    }

    public DataDeletionRequest(UUID tenantId, UUID customerId, LocalDate requestedOn, String note, UUID by, Instant now) {
        super(tenantId, by, now);
        this.customerId = customerId;
        this.requestedOn = requestedOn;
        this.note = note;
    }

    /** {@code status} is DONE or REFUSED; a refusal has a note. */
    public void decide(DeletionStatus status, String decisionNote, UUID by, Instant now) {
        this.status = status;
        this.decisionNote = decisionNote;
        this.decidedAt = now;
        this.decidedBy = by;
        touched(by, now);
    }

    public UUID getCustomerId() {
        return customerId;
    }
}
