package com.setupsworks.marunthagam.modules.catalog.domain;

import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** A company that makes medicines, sells them (marketer) or both (CAT-16). Never deleted, only made inactive. */
@Entity
@Table(name = "manufacturer")
public class Manufacturer extends TenantScopedEntity {

    @Column(nullable = false)
    private String name;

    @Column(name = "is_manufacturer", nullable = false)
    private boolean manufacturer;

    @Column(name = "is_marketer", nullable = false)
    private boolean marketer;

    private String gstin;

    @Column(name = "contact_person")
    private String contactPerson;

    private String phone;

    private String email;

    private String address;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    protected Manufacturer() {
    }

    public Manufacturer(UUID tenantId, CompanyDetails details, UUID by, Instant now) {
        super(tenantId, by, now);
        set(details);
    }

    /** Call it only when something differs: it always raises the version. */
    public void change(CompanyDetails details, UUID by, Instant now) {
        set(details);
        touched(by, now);
    }

    public CompanyDetails details() {
        return new CompanyDetails(name, manufacturer, marketer, gstin, contactPerson, phone, email, address, active);
    }

    private void set(CompanyDetails d) {
        this.name = d.name();
        this.manufacturer = d.manufacturer();
        this.marketer = d.marketer();
        this.gstin = d.gstin();
        this.contactPerson = d.contactPerson();
        this.phone = d.phone();
        this.email = d.email();
        this.address = d.address();
        this.active = d.active();
    }

    public String getName() {
        return name;
    }

    public boolean isManufacturer() {
        return manufacturer;
    }

    public boolean isMarketer() {
        return marketer;
    }

    public String getGstin() {
        return gstin;
    }

    public String getContactPerson() {
        return contactPerson;
    }

    public String getPhone() {
        return phone;
    }

    public String getEmail() {
        return email;
    }

    public String getAddress() {
        return address;
    }

    public boolean isActive() {
        return active;
    }
}
