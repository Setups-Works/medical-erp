package com.setupsworks.marunthagam.modules.accounting.dto.response;

import java.time.Instant;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code synced}: how many vouchers Zoho Books has. */
@Schema(name = "ZohoStatus")
public record ZohoStatusResponse(boolean connected, boolean enabled, String organisationId, String clientId,
        Instant lastOkAt, String lastError, long synced) {
}
