package com.setupsworks.marunthagam.modules.compliance.domain;

import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** What a {@link Pharmacist} holds; text is already tidied and blank is null. {@code userId}: the login they use. */
@Embeddable
public record PharmacistDetails(@Column(nullable = false) String name, @Column(name = "reg_no", nullable = false) String regNo,
        @JdbcTypeCode(SqlTypes.CHAR) @Column(name = "council_state", nullable = false, length = 2) String councilState,
        String qualification, String phone, @Column(name = "branch_id") UUID branchId,
        @Column(name = "valid_until") LocalDate validUntil, String notes,
        @Column(name = "is_active", nullable = false) boolean active, @Column(name = "user_id") UUID userId) {
}
