package com.setupsworks.marunthagam.modules.catalog.dto.response;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** One page of the medicines that must be stored cold (INV-14). */
@Schema(name = "ColdChainPage")
public record ColdChainPageResponse(List<Row> items, int page, int size, long total, int totalPages) {

    @Schema(name = "ColdChainItem")
    public record Row(UUID id, String code, String name, String manufacturerName, String dosageForm,
            UUID storageConditionId, String storageName, BigDecimal minTempC, BigDecimal maxTempC, boolean active) {
    }
}
