package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.time.Instant;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "AttachmentSummary")
public record PrescriptionAttachmentResponse(UUID id, String originalName, String contentType, long sizeBytes,
        String sha256, Instant createdAt) {
}
