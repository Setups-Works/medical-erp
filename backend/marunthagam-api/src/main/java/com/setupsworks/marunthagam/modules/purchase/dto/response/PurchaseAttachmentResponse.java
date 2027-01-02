package com.setupsworks.marunthagam.modules.purchase.dto.response;

import java.time.LocalDate;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.files.api.StoredFileInfo;

import io.swagger.v3.oas.annotations.media.Schema;

/** A paper attached to a purchase invoice. */
@Schema(name = "Attached")
public record PurchaseAttachmentResponse(UUID id, String ownerType, UUID ownerId, String label, LocalDate retainUntil,
        StoredFileInfo file) {
}
