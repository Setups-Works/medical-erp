package com.setupsworks.marunthagam.modules.purchase.dto.request;

import com.setupsworks.marunthagam.modules.purchase.domain.GoodsReceiptRules;

import io.swagger.v3.oas.annotations.media.Schema;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@Schema(name = "GoodsReceiptCancelRequest")
public record GoodsReceiptCancelRequest(@NotNull @Size(max = GoodsReceiptRules.REASON_MAX) String reason) {
}
