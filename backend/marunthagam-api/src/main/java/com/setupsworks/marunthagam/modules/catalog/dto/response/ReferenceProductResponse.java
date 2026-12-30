package com.setupsworks.marunthagam.modules.catalog.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** One medicine of the reference; {@code mrp} is only a hint. */
@Schema(name = "ReferenceProduct")
public record ReferenceProductResponse(String productId, String name, String composition, String dosageForm,
        String manufacturer, String packType, BigDecimal packQuantity, String packaging, BigDecimal mrp, String status,
        List<String> primaryUse, String therapeuticClass, String source, Instant fetchedAt) {
}
