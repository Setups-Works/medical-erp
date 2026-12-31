package com.setupsworks.marunthagam.modules.sales.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** A vehicle riders use. {@code registrationNo} has no spaces and capital letters. */
@Entity
@Table(name = "delivery_vehicle")
public class DeliveryVehicle extends FleetRecord {

    @Column(nullable = false)
    private String kind;

    @Column(name = "registration_no")
    private String registrationNo;

    @Column(name = "insurance_until")
    private LocalDate insuranceUntil;

    @Column(name = "pollution_until")
    private LocalDate pollutionUntil;

    protected DeliveryVehicle() {
    }

    public DeliveryVehicle(UUID tenantId, UUID branchId, UUID by, Instant now) {
        super(tenantId, branchId, by, now);
    }

    public void set(String kind, String registrationNo, LocalDate insuranceUntil, LocalDate pollutionUntil) {
        this.kind = kind;
        this.registrationNo = registrationNo;
        this.insuranceUntil = insuranceUntil;
        this.pollutionUntil = pollutionUntil;
    }

    public String getKind() {
        return kind;
    }

    public String getRegistrationNo() {
        return registrationNo;
    }

    public LocalDate getInsuranceUntil() {
        return insuranceUntil;
    }

    public LocalDate getPollutionUntil() {
        return pollutionUntil;
    }
}
