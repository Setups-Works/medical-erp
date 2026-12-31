package com.setupsworks.marunthagam.modules.tenancy.domain;

import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.Uuids;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * One run of practice mode for a business (AUT-12), with the practice company made for it. A session is active until it is ended; it is never deleted.
 */
@Entity
@Table(name = "practice_session")
public class PracticeSession extends TenantAudited {

    public enum Status { ACTIVE, ENDED }

    @Id
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    @Column(name = "started_at", nullable = false, updatable = false)
    private Instant startedAt;

    @Column(name = "started_by", updatable = false)
    private UUID startedBy;

    @Column(name = "ended_at")
    private Instant endedAt;

    @Column(name = "ended_by")
    private UUID endedBy;

    /** The company people practise in; null only for sessions that ended before practice companies existed. */
    @Column(name = "practice_tenant_id", updatable = false)
    private UUID practiceTenantId;

    protected PracticeSession() {
    }

    public static PracticeSession start(UUID tenantId, UUID practiceTenantId, UUID by, Instant now) {
        PracticeSession s = new PracticeSession();
        s.id = Uuids.v7();
        s.created(tenantId, by, now);
        s.status = Status.ACTIVE;
        s.practiceTenantId = practiceTenantId;
        s.startedAt = now;
        s.startedBy = by;
        return s;
    }

    /** Ends the session; ending twice is a programming error (the service answers 409 first). */
    public void end(UUID by, Instant now) {
        if (status != Status.ACTIVE) {
            throw new IllegalStateException("Practice session is already ended");
        }
        status = Status.ENDED;
        endedAt = now;
        endedBy = by;
        touched(by, now);
    }

    public boolean isActive() {
        return status == Status.ACTIVE;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public UUID getPracticeTenantId() {
        return practiceTenantId;
    }

    public UUID getId() {
        return id;
    }

    public Status getStatus() {
        return status;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public UUID getStartedBy() {
        return startedBy;
    }

    public Instant getEndedAt() {
        return endedAt;
    }
}
