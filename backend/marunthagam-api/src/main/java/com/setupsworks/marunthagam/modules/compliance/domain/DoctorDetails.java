package com.setupsworks.marunthagam.modules.compliance.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** What a {@link Doctor} holds; text is already tidied and blank is null. */
@Embeddable
public record DoctorDetails(@Column(nullable = false) String name, String qualification,
        @Column(name = "reg_no") String regNo,
        @JdbcTypeCode(SqlTypes.CHAR) @Column(name = "council_state", length = 2) String councilState,
        String specialisation, String clinic, String phone, @Column(name = "address_line1") String line1,
        @Column(name = "address_line2") String line2, String pincode,
        @JdbcTypeCode(SqlTypes.CHAR) @Column(name = "state_code", length = 2) String stateCode, String district,
        String city, @Column(name = "is_active", nullable = false) boolean active) {
}
