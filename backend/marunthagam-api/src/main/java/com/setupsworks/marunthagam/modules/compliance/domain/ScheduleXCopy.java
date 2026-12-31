package com.setupsworks.marunthagam.modules.compliance.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;

import org.springframework.data.domain.Persistable;

/** Where the duplicate copy of a Schedule X prescription is filed and until when. Evidence: recorded once, never changed. */
@Entity
@Table(name = "schedule_x_copy")
public class ScheduleXCopy implements Persistable<ScheduleXCopy.Key> {

    @Embeddable
    public record Key(@Column(name = "tenant_id") UUID tenantId, @Column(name = "prescription_id") UUID prescriptionId) {
    }

    @EmbeddedId
    private Key id;

    @Column(name = "file_reference", nullable = false, updatable = false)
    private String fileReference;

    @Column(name = "retain_until", nullable = false, updatable = false)
    private LocalDate retainUntil;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    @Transient
    private boolean fresh;

    protected ScheduleXCopy() {
    }

    public ScheduleXCopy(Key id, String fileReference, LocalDate retainUntil, UUID by, Instant now) {
        this.id = id;
        this.fileReference = fileReference;
        this.retainUntil = retainUntil;
        this.createdAt = now;
        this.createdBy = by;
        this.fresh = true;
    }

    @Override
    public Key getId() {
        return id;
    }

    /** The key is always set, so Spring Data would otherwise look for the row before inserting it. */
    @Override
    public boolean isNew() {
        return fresh;
    }
}
