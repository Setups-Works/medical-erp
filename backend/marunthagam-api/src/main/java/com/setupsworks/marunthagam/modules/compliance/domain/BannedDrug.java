package com.setupsworks.marunthagam.modules.compliance.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;
import com.setupsworks.marunthagam.modules.compliance.domain.BannedDrugRules.Kind;
import com.setupsworks.marunthagam.modules.compliance.domain.BannedDrugRules.Status;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * A banned or recalled drug the pharmacy recorded from a notice (CAT-12, CMP-06). Never edited or deleted: lifting it is
 * the only change.
 */
@Entity
@Table(name = "compliance_banned_drug")
public class BannedDrug extends TenantScopedEntity {

    /** What the notice says; text is already tidied and blank is null. */
    public record Notice(Kind kind, String title, String batchNo, String referenceNo, LocalDate notifiedOn,
            String sourceNote, String reason) {
    }

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private Kind kind;

    @Column(nullable = false, updatable = false)
    private String title;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "item_id", updatable = false)
    private ComplianceMedicine item;

    @Column(name = "batch_no", updatable = false)
    private String batchNo;

    @Column(name = "reference_no", nullable = false, updatable = false)
    private String referenceNo;

    @Column(name = "notified_on", nullable = false, updatable = false)
    private LocalDate notifiedOn;

    @Column(name = "source_note", updatable = false)
    private String sourceNote;

    @Column(updatable = false)
    private String reason;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    @Column(name = "lifted_on")
    private LocalDate liftedOn;

    @Column(name = "lifted_note")
    private String liftedNote;

    @Column(name = "idempotency_key", updatable = false)
    private UUID idempotencyKey;

    protected BannedDrug() {
    }

    /** {@code item} null: the notice is not linked to a medicine, so it blocks nothing. */
    public BannedDrug(UUID tenantId, Notice notice, ComplianceMedicine item, UUID idempotencyKey, UUID by, Instant now) {
        super(tenantId, by, now);
        this.kind = notice.kind();
        this.title = notice.title();
        this.item = item;
        this.batchNo = notice.batchNo();
        this.referenceNo = notice.referenceNo();
        this.notifiedOn = notice.notifiedOn();
        this.sourceNote = notice.sourceNote();
        this.reason = notice.reason();
        this.status = Status.ACTIVE;
        this.idempotencyKey = idempotencyKey;
    }

    /** ACTIVE to LIFTED, once. */
    public void lift(LocalDate on, String note, UUID by, Instant now) {
        this.status = Status.LIFTED;
        this.liftedOn = on;
        this.liftedNote = note;
        touched(by, now);
    }

    public Kind getKind() {
        return kind;
    }

    public String getTitle() {
        return title;
    }

    public ComplianceMedicine getItem() {
        return item;
    }

    public String getBatchNo() {
        return batchNo;
    }

    public String getReferenceNo() {
        return referenceNo;
    }

    public LocalDate getNotifiedOn() {
        return notifiedOn;
    }

    public String getSourceNote() {
        return sourceNote;
    }

    public String getReason() {
        return reason;
    }

    public Status getStatus() {
        return status;
    }

    public LocalDate getLiftedOn() {
        return liftedOn;
    }

    public String getLiftedNote() {
        return liftedNote;
    }
}
