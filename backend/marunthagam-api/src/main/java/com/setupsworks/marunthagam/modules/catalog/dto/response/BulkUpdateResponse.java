package com.setupsworks.marunthagam.modules.catalog.dto.response;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.catalog.dto.request.ItemStatusFilter;

import io.swagger.v3.oas.annotations.media.Schema;

/** A bulk update. {@code version} is also the response's ETag. */
@Schema(name = "BulkJobView")
public record BulkUpdateResponse(UUID id, long jobNumber, String number, String entity, String status, Filter filter,
        Map<String, String> changes, int affectedCount, String rejectReason, UUID createdBy, String createdByName,
        Instant createdAt, UUID approvedBy, String approvedByName, Instant approvedAt, UUID rejectedBy,
        String rejectedByName, Instant rejectedAt, Instant appliedAt, Instant updatedAt, long version) {

    @Schema(name = "BulkFilter")
    public record Filter(String q, UUID manufacturerId, String dosageForm, String schedule, ItemStatusFilter status) {
    }
}
