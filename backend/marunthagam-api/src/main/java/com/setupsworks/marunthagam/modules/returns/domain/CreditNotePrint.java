package com.setupsworks.marunthagam.modules.returns.domain;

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

/** One printed copy of a credit note. Copy 1 is the original. Written once, never changed. */
@Entity
@Table(name = "sales_credit_note_print_log")
public class CreditNotePrint implements Persistable<UUID> {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "credit_note_id", nullable = false, updatable = false)
    private UUID creditNoteId;

    @Column(name = "copy_no", nullable = false, updatable = false)
    private int copyNo;

    @Column(name = "printed_by", updatable = false)
    private UUID printedBy;

    @Column(name = "printed_at", nullable = false, updatable = false)
    private Instant printedAt;

    @Column(name = "idempotency_key", updatable = false)
    private UUID idempotencyKey;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    @Transient
    private boolean added;

    protected CreditNotePrint() {
    }

    public CreditNotePrint(UUID tenantId, UUID creditNoteId, int copyNo, UUID by, UUID idempotencyKey, Instant now) {
        this.id = Uuids.v7();
        this.tenantId = tenantId;
        this.creditNoteId = creditNoteId;
        this.copyNo = copyNo;
        this.printedBy = by;
        this.printedAt = now.truncatedTo(ChronoUnit.MICROS); // what PostgreSQL keeps
        this.idempotencyKey = idempotencyKey;
        this.createdAt = printedAt;
        this.createdBy = by;
        this.added = true;
    }

    @Override
    public UUID getId() {
        return id;
    }

    /** Only a copy made here is new; one read from the database never is. */
    @Override
    public boolean isNew() {
        return added;
    }

    public boolean isDuplicate() {
        return copyNo > 1;
    }

    public UUID getCreditNoteId() {
        return creditNoteId;
    }

    public int getCopyNo() {
        return copyNo;
    }

    public UUID getPrintedBy() {
        return printedBy;
    }

    public Instant getPrintedAt() {
        return printedAt;
    }
}
