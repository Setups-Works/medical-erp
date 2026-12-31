package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * {@code marginPct}: of the first-expiry batch, only for a person who may see margins and only among substitutes.
 * {@code blockedReason}: set when the whole medicine is on the banned and recalled list, so the counter says why
 * nothing can be sold instead of "no stock".
 */
@Schema(name = "PosItem")
public record PosItemResponse(UUID id, String code, String name, String genericName, String composition,
        String manufacturerName, String packLabel, String unitsPerPack, String hsnCode, String schedule,
        String gstRate, boolean discontinued, boolean barcodeMatch, List<PosBatchResponse> batches, String marginPct,
        String blockedReason, @Schema(description = "Rack it is kept on at this branch") String rack) {
/** With the rack it is kept on; null changes nothing. */
    public PosItemResponse on(String place) {
        return place == null ? this : new PosItemResponse(id, code, name, genericName, composition, manufacturerName, packLabel, unitsPerPack, hsnCode, schedule,
                gstRate, discontinued, barcodeMatch, batches, marginPct, blockedReason, place);
    }

    public PosItemResponse blocked(String reason) {
        return new PosItemResponse(id, code, name, genericName, composition, manufacturerName, packLabel, unitsPerPack, hsnCode, schedule,
                gstRate, discontinued, barcodeMatch, batches, marginPct, reason, rack);
    }
}
