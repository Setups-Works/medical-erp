package com.setupsworks.marunthagam.modules.sales.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import org.hibernate.annotations.Immutable;

/** The kinds of vehicle to choose from; the same for every business. */
@Entity
@Immutable
@Table(name = "delivery_vehicle_kind")
public class DeliveryVehicleKind {

    @Id
    private String code;

    @Column(name = "sort_order")
    private int sortOrder;

    private String label;

    protected DeliveryVehicleKind() {
    }

    public String getCode() {
        return code;
    }

    public String getLabel() {
        return label;
    }
}
