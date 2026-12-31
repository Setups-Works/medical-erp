package com.setupsworks.marunthagam.modules.sales.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** Someone who delivers for a branch. */
@Entity
@Table(name = "delivery_rider")
public class DeliveryRider extends FleetRecord {

    @Column(nullable = false)
    private String phone;

    @Column(name = "vehicle_id")
    private UUID vehicleId;

    @Column(name = "shift_id")
    private UUID shiftId;

    @Column(name = "licence_until")
    private LocalDate licenceUntil;

    protected DeliveryRider() {
    }

    public DeliveryRider(UUID tenantId, UUID branchId, UUID by, Instant now) {
        super(tenantId, branchId, by, now);
    }

    public void set(String phone, UUID vehicleId, UUID shiftId, LocalDate licenceUntil) {
        this.phone = phone;
        this.vehicleId = vehicleId;
        this.shiftId = shiftId;
        this.licenceUntil = licenceUntil;
    }

    public String getPhone() {
        return phone;
    }

    public UUID getVehicleId() {
        return vehicleId;
    }

    public UUID getShiftId() {
        return shiftId;
    }

    public LocalDate getLicenceUntil() {
        return licenceUntil;
    }
}
