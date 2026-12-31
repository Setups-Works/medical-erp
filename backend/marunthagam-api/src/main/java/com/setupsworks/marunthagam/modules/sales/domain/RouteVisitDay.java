package com.setupsworks.marunthagam.modules.sales.domain;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/** A day on which a route is visited, 1 Monday to 7 Sunday. The days of a route are written anew when they change. */
@Entity
@Table(name = "route_visit_day")
@IdClass(RouteVisitDay.Key.class)
public class RouteVisitDay {

    public record Key(UUID tenantId, UUID routeId, int weekday) {
    }

    @Id
    @Column(name = "tenant_id")
    private UUID tenantId;

    @Id
    @Column(name = "route_id")
    private UUID routeId;

    @Id
    private int weekday;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "updated_by")
    private UUID updatedBy;

    @Version
    private Long version;

    protected RouteVisitDay() {
    }

    public RouteVisitDay(UUID tenantId, UUID routeId, int weekday, UUID by, Instant now) {
        this.tenantId = tenantId;
        this.routeId = routeId;
        this.weekday = weekday;
        this.createdAt = now;
        this.createdBy = by;
        this.updatedAt = now;
        this.updatedBy = by;
    }

    public UUID getRouteId() {
        return routeId;
    }

    public int getWeekday() {
        return weekday;
    }
}
