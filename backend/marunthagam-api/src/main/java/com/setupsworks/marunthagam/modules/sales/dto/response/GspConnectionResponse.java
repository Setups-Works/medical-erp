package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.time.Instant;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "GspConnection")
public record GspConnectionResponse(boolean connected, String einvoiceUrl, String ewayUrl, String authHeader, Instant lastOkAt, String lastError, Instant lastErrorAt, Long version, String cancelUrl,
        List<String> extraHeaders) {
}
