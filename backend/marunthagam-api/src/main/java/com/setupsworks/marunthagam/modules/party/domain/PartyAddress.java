package com.setupsworks.marunthagam.modules.party.domain;

import java.time.Instant;
import java.util.UUID;

import com.setupsworks.marunthagam.common.persistence.TenantScopedEntity;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

/** A place of a {@link Party}. At most one of them is the billing address. */
@Entity
@Table(name = "party_address")
public class PartyAddress extends TenantScopedEntity {

    public static final String BILLING = "BILLING";

    /** {@code type}: an option of the address types. Already checked; null = not given. */
    public record Details(String type, String name, String line1, String line2, String pincode, String stateCode,
            String district, String city) {
    }

    @Column(name = "party_id", nullable = false, updatable = false)
    private UUID partyId;

    @Column(name = "address_type", nullable = false)
    private String type;

    private String name;

    @Column(nullable = false)
    private String line1;

    private String line2;

    @Column(nullable = false)
    private String pincode;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "state_code", nullable = false, length = 2)
    private String stateCode;

    private String district;

    @Column(nullable = false)
    private String city;

    protected PartyAddress() {
    }

    public PartyAddress(Party party, Details d, UUID by, Instant now) {
        super(party.getTenantId(), by, now);
        this.partyId = party.getId();
        this.type = d.type();
        this.name = d.name();
        place(d);
    }

    /** The place only: its type and name stay. */
    public void move(Details d, UUID by, Instant now) {
        place(d);
        touched(by, now);
    }

    private void place(Details d) {
        this.line1 = d.line1();
        this.line2 = d.line2();
        this.pincode = d.pincode();
        this.stateCode = d.stateCode();
        this.district = d.district();
        this.city = d.city();
    }

    public UUID getPartyId() {
        return partyId;
    }

    public String getType() {
        return type;
    }

    public String getName() {
        return name;
    }

    public String getLine1() {
        return line1;
    }

    public String getLine2() {
        return line2;
    }

    public String getPincode() {
        return pincode;
    }

    public String getStateCode() {
        return stateCode;
    }

    public String getDistrict() {
        return district;
    }

    public String getCity() {
        return city;
    }
}
