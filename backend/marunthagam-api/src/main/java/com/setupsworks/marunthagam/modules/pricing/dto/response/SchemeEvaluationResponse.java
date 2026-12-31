package com.setupsworks.marunthagam.modules.pricing.dto.response;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import io.swagger.v3.oas.annotations.media.Schema;

/** {@code tradeDiscountPct} and {@code cashDiscountPct} are the customer's defaults (null without a customer). */
@Schema(name = "SchemeEvaluation")
public record SchemeEvaluationResponse(LocalDate date, String billSpend, List<Line> lines, ValueDiscount valueDiscount,
        FreeGoods freeGoods, String discountOrder, String tradeDiscountPct, String cashDiscountPct) {

    @Schema(name = "SchemeLineResult")
    public record Line(int index, UUID itemId, UUID schemeId, String schemeName, String schemePct, boolean retailerWise) {
    }

    @Schema(name = "SchemeValueResult")
    public record ValueDiscount(UUID schemeId, String schemeName, String discountPct, String spend, String minSpend,
            boolean retailerWise) {
    }

    @Schema(name = "SchemeFreeGoodsResult")
    public record FreeGoods(UUID schemeId, String schemeName, UUID freeItemId, String freeItemName, String freeQty,
            String spend, String minSpend, boolean retailerWise) {
    }
}
