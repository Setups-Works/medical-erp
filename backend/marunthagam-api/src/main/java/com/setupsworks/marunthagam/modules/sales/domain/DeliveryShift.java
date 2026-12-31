package com.setupsworks.marunthagam.modules.sales.domain;

import java.time.Instant;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Hours riders work, in Indian wall-clock time; they may run past midnight. {@code days}: 1 Monday to 7 Sunday. */
@Entity
@Table(name = "delivery_shift")
public class DeliveryShift extends FleetRecord {

    @Column(name = "starts_at", nullable = false)
    private LocalTime startsAt;

    @Column(name = "ends_at", nullable = false)
    private LocalTime endsAt;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(nullable = false)
    private List<Integer> days;

    protected DeliveryShift() {
    }

    public DeliveryShift(UUID tenantId, UUID branchId, UUID by, Instant now) {
        super(tenantId, branchId, by, now);
    }

    public void set(LocalTime startsAt, LocalTime endsAt, List<Integer> days) {
        this.startsAt = startsAt;
        this.endsAt = endsAt;
        this.days = days;
    }

    public LocalTime getStartsAt() {
        return startsAt;
    }

    public LocalTime getEndsAt() {
        return endsAt;
    }

    public List<Integer> getDays() {
        return days;
    }
}
