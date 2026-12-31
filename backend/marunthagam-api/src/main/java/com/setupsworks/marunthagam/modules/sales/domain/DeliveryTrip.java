package com.setupsworks.marunthagam.modules.sales.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/** Packed challans put on a route and vehicle for a day (WHS-12). Its id is made by the screen, so sending it twice plans it once. */
@Entity
@Table(name = "delivery_trip")
public class DeliveryTrip extends TenantScopedEntity {

    public enum Status {
        PLANNED, CANCELLED
    }

    @Column(name = "trip_date", nullable = false, updatable = false)
    private LocalDate date;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "route_id", nullable = false, updatable = false)
    private SalesRoute route;

    @Column(name = "vehicle_no", nullable = false, updatable = false)
    private String vehicleNo;

    @Column(nullable = false, updatable = false)
    private String driver;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    protected DeliveryTrip() {
    }

    public DeliveryTrip(UUID id, UUID tenantId, LocalDate date, SalesRoute route, String vehicleNo, String driver, UUID by,
            Instant now) {
        super(id, tenantId, by, now);
        this.date = date;
        this.route = route;
        this.vehicleNo = vehicleNo;
        this.driver = driver;
        this.status = Status.PLANNED;
    }

    public void cancel(UUID by, Instant now) {
        touched(by, now);
        this.status = Status.CANCELLED;
    }

    public LocalDate getDate() {
        return date;
    }

    public String getRouteName() {
        return route.getName();
    }

    public String getVehicleNo() {
        return vehicleNo;
    }

    public String getDriver() {
        return driver;
    }

    public Status getStatus() {
        return status;
    }
}
