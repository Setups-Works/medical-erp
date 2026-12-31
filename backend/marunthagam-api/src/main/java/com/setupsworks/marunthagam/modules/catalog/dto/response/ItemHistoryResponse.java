package com.setupsworks.marunthagam.modules.catalog.dto.response;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** One change. {@code before} / {@code after} hold only the values that changed (null for a creation). */
@Schema(name = "ItemHistoryEntry")
public record ItemHistoryResponse(UUID id, Instant at, String userName, String action, String actionLabel,
        String summary, Map<String, Object> before, Map<String, Object> after) {
}
