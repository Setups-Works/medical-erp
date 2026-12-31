package com.setupsworks.marunthagam.modules.party.domain;

import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** Someone to call or write to at a {@link Party}. One of them is the primary contact. */
@Entity
@Table(name = "party_contact")
public class ContactPerson extends TenantScopedEntity {

    public static final String PRIMARY = "PRIMARY";

    /** {@code type}: an option of the contact types. Already checked; null = not given. */
    public record Details(String type, String person, String designation, String email, String mobile,
            String officeNo) {
    }

    @Column(name = "party_id", nullable = false, updatable = false)
    private UUID partyId;

    @Column(name = "contact_type", nullable = false)
    private String type;

    @Column(nullable = false)
    private String person;

    private String designation;

    private String email;

    private String mobile;

    @Column(name = "office_no")
    private String officeNo;

    protected ContactPerson() {
    }

    public ContactPerson(Party party, Details d, UUID by, Instant now) {
        super(party.getTenantId(), by, now);
        this.partyId = party.getId();
        this.type = d.type();
        this.person = d.person();
        this.designation = d.designation();
        this.email = d.email();
        this.mobile = d.mobile();
        this.officeNo = d.officeNo();
    }

    public void change(String person, String mobile, UUID by, Instant now) {
        this.person = person;
        this.mobile = mobile;
        touched(by, now);
    }

    public String getType() {
        return type;
    }

    public String getPerson() {
        return person;
    }

    public String getDesignation() {
        return designation;
    }

    public String getEmail() {
        return email;
    }

    public String getMobile() {
        return mobile;
    }

    public String getOfficeNo() {
        return officeNo;
    }
}
