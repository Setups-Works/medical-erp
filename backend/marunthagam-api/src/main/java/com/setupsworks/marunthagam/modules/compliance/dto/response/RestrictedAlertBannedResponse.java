package com.setupsworks.marunthagam.modules.compliance.dto.response;

import io.swagger.v3.oas.annotations.media.Schema;

/** An ACTIVE banned or recalled entry linked to the medicine ({@code batchNo} null = every batch). */
@Schema(name = "RestrictedAlertBanned")
public record RestrictedAlertBannedResponse(boolean active, String kind, String title, String batchNo, String referenceNo,
        int entryCount) {
}
