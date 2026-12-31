package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(name = "GiftVoucherPage", description = "outstanding: what customers can still spend; expiredBalance: what is left on expired vouchers that aren't closed.")
public record GiftVoucherPageResponse(List<GiftVoucherResponse> items, int page, int size, long totalItems, int totalPages, String outstanding, String expiredBalance, long expiredCount) {
}
