package com.setupsworks.marunthagam.modules.catalog.domain;

import java.io.Serializable;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * What the pharmacy recorded about one drug schedule (CAT-03); null = not confirmed yet. The row exists only once
 * something was recorded, and its version then starts at 1, so 0 always means "nothing recorded".
 */
@Entity
@IdClass(ScheduleRule.Key.class)
@Table(name = "schedule_rule")
public class ScheduleRule {

    public record Key(UUID tenantId, String scheduleCode) implements Serializable {
    }

    @Id
    @Column(name = "tenant_id")
    private UUID tenantId;

    @Id
    @Column(name = "schedule_code")
    private String scheduleCode;

    @Column(name = "rx_required")
    private Boolean rxRequired;

    @Column(name = "register_required")
    private Boolean registerRequired;

    @JdbcTypeCode(SqlTypes.SMALLINT)
    @Column(name = "retention_years")
    private Integer retentionYears;

    private String source;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "updated_by")
    private UUID updatedBy;

    /** Null until saved, which is how Spring Data knows a new row. */
    @Version
    @Column(nullable = false)
    private Long version;

    protected ScheduleRule() {
    }

    /** Nothing recorded yet: call {@link #record} before saving. */
    public ScheduleRule(UUID tenantId, String scheduleCode, UUID by, Instant now) {
        this.tenantId = tenantId;
        this.scheduleCode = scheduleCode;
        this.createdAt = now.truncatedTo(ChronoUnit.MICROS);
        this.createdBy = by;
    }

    /** The whole set of values. Call it only when something differs: it always raises the version. */
    public void record(Boolean rxRequired, Boolean registerRequired, Integer retentionYears, String source, UUID by,
            Instant now) {
        this.rxRequired = rxRequired;
        this.registerRequired = registerRequired;
        this.retentionYears = retentionYears;
        this.source = source;
        this.updatedAt = now.truncatedTo(ChronoUnit.MICROS);
        this.updatedBy = by;
    }

    @PrePersist
    void firstVersion() {
        this.version = 1L;
    }

    public String getScheduleCode() {
        return scheduleCode;
    }

    public Boolean getRxRequired() {
        return rxRequired;
    }

    public Boolean getRegisterRequired() {
        return registerRequired;
    }

    public Integer getRetentionYears() {
        return retentionYears;
    }

    public String getSource() {
        return source;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public long getVersion() {
        return version == null ? 0 : version;
    }
}
