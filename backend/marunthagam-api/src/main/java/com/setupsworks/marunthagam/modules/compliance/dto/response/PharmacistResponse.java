package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * {@code expiry} is EXPIRED, EXPIRING or null; {@code status} is ACTIVE or INACTIVE. {@code userId} is the login this
 * pharmacist uses, {@code mine} says it is the caller's own.
 */
@Schema(name = "Pharmacist")
public record PharmacistResponse(UUID id, String name, String regNo, String councilState, String councilStateName,
        String qualification, String phone, UUID branchId, String branchName, LocalDate validUntil, String expiry,
        String notes, String status, UUID userId, String userName, boolean mine, Instant updatedAt, long version) {
}
