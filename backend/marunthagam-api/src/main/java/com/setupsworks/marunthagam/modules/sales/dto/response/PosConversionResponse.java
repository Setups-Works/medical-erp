package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** Give {@code qty} packs or {@code looseQty} units of {@code item} from its first batch instead of line {@code line} (from 0). */
@Schema(name = "PosConversion")
public record PosConversionResponse(int line, UUID fromItemId, String fromName, PosItemResponse item, UUID batchId, String qty, String looseQty,
        String saving, String marginPct) {
}
