package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * {@code interState}: IGST is charged, because the place of supply is another state than the shop's (GST-01).
 * {@code couponProblem}: why the typed code takes nothing off; the bill can't be saved with such a code.
 */
@Schema(name = "PosQuote")
public record PosQuoteResponse(List<PosLineResponse> lines, PosTotalsResponse totals, List<PosServiceResponse> services, boolean interState, List<PosOfferResponse> offers,
        String couponProblem, List<UUID> onlineOnlyItemIds) {
}
