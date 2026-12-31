package com.setupsworks.marunthagam.modules.catalog.domain;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

/**
 * One change to many medicines (PLT-25): which medicines, which fields get which value, and the decision about it. Never
 * deleted, and once it is applied or rejected it never changes again (a trigger enforces both).
 */
@Entity
@Table(name = "bulk_update_job")
public class BulkUpdateJob extends TenantScopedEntity {

    /** The only kind of master so far. */
    public static final String ENTITY_ITEM = "ITEM";

    @Column(name = "job_number", nullable = false, updatable = false)
    private long jobNumber;

    @Column(nullable = false, updatable = false)
    private String entity;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, updatable = false, columnDefinition = "jsonb")
    private BulkItemFilter filter;

    /** Field key to new value; null clears the field. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, updatable = false, columnDefinition = "jsonb")
    private Map<String, String> changes;

    @Column(name = "affected_count", nullable = false, updatable = false)
    private int affectedCount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private BulkStatus status;

    @Column(name = "approved_by")
    private UUID approvedBy;

    @Column(name = "approved_at")
    private Instant approvedAt;

    @Column(name = "rejected_by")
    private UUID rejectedBy;

    @Column(name = "rejected_at")
    private Instant rejectedAt;

    @Column(name = "reject_reason")
    private String rejectReason;

    @Column(name = "applied_at")
    private Instant appliedAt;

    protected BulkUpdateJob() {
    }

    /** {@code waiting}: it needs a second person; otherwise its change is applied in the same transaction. */
    public BulkUpdateJob(UUID tenantId, long jobNumber, BulkItemFilter filter, Map<String, String> changes,
            int affectedCount, boolean waiting, UUID by, Instant now) {
        super(tenantId, by, now);
        this.jobNumber = jobNumber;
        this.entity = ENTITY_ITEM;
        this.filter = filter;
        this.changes = new LinkedHashMap<>(changes);
        this.affectedCount = affectedCount;
        this.status = waiting ? BulkStatus.PENDING_APPROVAL : BulkStatus.APPLIED;
        this.appliedAt = waiting ? null : getCreatedAt();
    }

    public void approve(UUID by, Instant now) {
        this.status = BulkStatus.APPLIED;
        this.approvedBy = by;
        this.approvedAt = now.truncatedTo(ChronoUnit.MICROS);
        this.appliedAt = approvedAt;
        touched(by, now);
    }

    public void reject(String reason, UUID by, Instant now) {
        this.status = BulkStatus.REJECTED;
        this.rejectedBy = by;
        this.rejectedAt = now.truncatedTo(ChronoUnit.MICROS);
        this.rejectReason = reason;
        touched(by, now);
    }

    public boolean isWaiting() {
        return status == BulkStatus.PENDING_APPROVAL;
    }

    public long getJobNumber() {
        return jobNumber;
    }

    public String getEntity() {
        return entity;
    }

    public BulkItemFilter getFilter() {
        return filter;
    }

    public Map<String, String> getChanges() {
        return changes;
    }

    public int getAffectedCount() {
        return affectedCount;
    }

    public BulkStatus getStatus() {
        return status;
    }

    public UUID getApprovedBy() {
        return approvedBy;
    }

    public Instant getApprovedAt() {
        return approvedAt;
    }

    public UUID getRejectedBy() {
        return rejectedBy;
    }

    public Instant getRejectedAt() {
        return rejectedAt;
    }

    public String getRejectReason() {
        return rejectReason;
    }

    public Instant getAppliedAt() {
        return appliedAt;
    }
}
