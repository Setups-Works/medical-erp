package com.setupsworks.marunthagam.modules.compliance.dto.response;

import java.time.Instant;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "UploadedAttachment")
public record UploadedAttachmentResponse(UUID id, String originalName, String contentType, long sizeBytes,
        String sha256, Instant createdAt) {
}
